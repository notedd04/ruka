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
    val lastUsedAt: String
)

data class ComputeBridgeHealth(
    val configured: Boolean = false,
    val reachable: Boolean = false,
    val latencyMs: Long = 0L,
    val statusLabel: String = "Not configured",
    val detail: String = "Add a Colab tunnel or local runner URL to offload heavy builds."
)

data class RemoteComputeState(
    val githubConnected: Boolean = false,
    val githubUsername: String = "",
    val codespaces: List<CodespaceSummary> = emptyList(),
    val codespacesStatus: String = "Connect GitHub to list or launch cloud dev boxes",
    val bridgeHealth: ComputeBridgeHealth = ComputeBridgeHealth(),
    val isBusy: Boolean = false,
    val lastTaskOutput: String = ""
)

/**
 * Friendly, professional Remote Compute hub connecting GitHub Codespaces and Google Colab / Labs
 * companion runners without requiring advanced CLI setup.
 */
class RemoteComputeManager(
    private val keyVault: EncryptedKeyVault,
    private val httpClient: OkHttpClient
) {
    fun hasGithubToken(): Boolean = keyVault.getCustomKey(GITHUB_PAT_ALIAS).isNotBlank()

    fun saveGithubToken(token: String) {
        keyVault.saveCustomKey(GITHUB_PAT_ALIAS, token.trim())
    }

    fun clearGithubToken() {
        keyVault.saveCustomKey(GITHUB_PAT_ALIAS, "")
    }

    suspend fun refreshCodespaces(): Result<Pair<String, List<CodespaceSummary>>> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = keyVault.getCustomKey(GITHUB_PAT_ALIAS)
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

    suspend fun controlCodespace(codespaceName: String, action: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val pat = keyVault.getCustomKey(GITHUB_PAT_ALIAS)
            require(pat.isNotBlank()) { "Connect GitHub Codespaces before controlling an environment." }
            val cleanName = codespaceName.trim()
            require(cleanName.isNotBlank()) { "Codespace name is required." }
            val normalizedAction = when (action.trim().lowercase()) {
                "start", "resume", "wake" -> "start"
                "stop", "pause", "sleep" -> "stop"
                else -> throw IllegalArgumentException("Unsupported Codespace action: $action")
            }
            val url = "https://api.github.com/user/codespaces/${URLEncoder.encode(cleanName, "UTF-8")}/$normalizedAction"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $pat")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "AIO-Mobile/3.1")
                .post("{}".toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    throw IllegalStateException("GitHub $normalizedAction HTTP ${resp.code}: ${msg.ifBlank { "failed" }}")
                }
                val newState = runCatching { JSONObject(raw).optString("state") }.getOrNull().orEmpty()
                "Codespace $cleanName -> $normalizedAction (${newState.ifBlank { "requested" }})"
            }
        }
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
            "https://github.com/settings/tokens/new?scopes=codespace,read:user&description=AIO%20Mobile%20Codespaces"
        const val GITHUB_CODESPACES_WEB_URL = "https://github.com/codespaces"
        const val GOOGLE_COLAB_NEW_URL = "https://colab.research.google.com/#create=true"
        const val GOOGLE_AI_STUDIO_URL = "https://aistudio.google.com/"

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

        fun parseCodespacesResponse(rawJson: String): List<CodespaceSummary> {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("codespaces") ?: JSONArray()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val repo = obj.optJSONObject("repository")?.optString("full_name").orEmpty()
                    val branch = obj.optJSONObject("git_status")?.optString("ref").orEmpty()
                    val machine = obj.optJSONObject("machine")?.optString("display_name")
                        ?.ifBlank { obj.optJSONObject("machine")?.optString("name").orEmpty() }
                        .orEmpty()
                    add(
                        CodespaceSummary(
                            name = obj.optString("name"),
                            displayName = obj.optString("display_name").ifBlank { obj.optString("name") },
                            repository = repo,
                            branch = branch,
                            state = obj.optString("state", "Unknown"),
                            machineName = machine,
                            webUrl = obj.optString("web_url", GITHUB_CODESPACES_WEB_URL),
                            lastUsedAt = obj.optString("last_used_at", "")
                        )
                    )
                }
            }
        }
    }
}
