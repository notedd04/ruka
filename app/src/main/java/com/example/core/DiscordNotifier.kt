package com.example.core

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "DiscordNotifier"

object DiscordNotifier {
    private val client = OkHttpClient()

    suspend fun sendBuildEmbed(
        webhookUrl: String,
        appName: String,
        version: String,
        sha256: String,
        apkDownloadUrl: String?,
        changelog: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val url = webhookUrl.trim()
        if (url.isBlank() || !url.startsWith("https://discord.com/api/webhooks/")) {
            return@withContext Result.failure(IllegalArgumentException("Invalid Discord webhook URL."))
        }
        try {
            val embed = JSONObject().apply {
                put("title", "🚀 AIO Mobile Foundry Build Ready: $appName v$version")
                put("description", changelog.ifBlank { "Successful build packaged with verified SHA-256 integrity." })
                put("color", 39423) // Cobalt blue
                put("fields", JSONArray().apply {
                    put(JSONObject().apply {
                        put("name", "SHA-256 Checksum")
                        put("value", "`$sha256`")
                        put("inline", false)
                    })
                    if (!apkDownloadUrl.isNullOrBlank()) {
                        put(JSONObject().apply {
                            put("name", "Direct Artifact Link")
                            put("value", "[Download APK / Bundle]($apkDownloadUrl)")
                            put("inline", false)
                        })
                    }
                })
                put("footer", JSONObject().apply {
                    put("text", "AIO Mobile Universal Software Foundry • GitHub CI/CD")
                })
            }

            val payload = JSONObject().apply {
                put("username", "AIO Foundry Bot")
                put("embeds", JSONArray().put(embed))
            }

            val req = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    Result.success(Unit)
                } else {
                    val err = resp.body?.string().orEmpty()
                    Result.failure(IllegalStateException("Discord webhook HTTP ${resp.code}: $err"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to dispatch Discord build embed", e)
            Result.failure(e)
        }
    }
}
