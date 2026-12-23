package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

data class ParsedBridgeMessage(
    val id: String,
    val method: String,
    val args: JSONObject
)

object WebViewBridgeSecurity {
    val ALLOWED_ORIGIN_RULES: Set<String> = setOf(
        "https://aio.local",
        "https://*.aio.local",
        "https://aio.ark.local"
    )

    fun isAllowedBridgeOrigin(origin: Uri?): Boolean {
        if (origin == null) return false
        val scheme = origin.scheme?.lowercase().orEmpty()
        if (scheme != "https") return false
        val host = origin.host?.lowercase()?.trim().orEmpty()
        if (host.isEmpty()) return false
        val port = origin.port
        if (port != -1 && port != 443) return false
        return host == "aio.local" ||
            host.endsWith(".aio.local") ||
            host == "aio.ark.local"
    }

    fun parseBridgeMessage(raw: String?): ParsedBridgeMessage? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text.length > 4_000_000) return null
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val method = obj.optString("method", "").trim()
        if (method.isEmpty() || method.length > 96) return null
        val id = obj.optString("id", "").trim().take(128)
        val args = when (val rawArgs = obj.opt("args")) {
            is JSONObject -> rawArgs
            is String -> if (rawArgs.isBlank()) JSONObject() else runCatching { JSONObject(rawArgs) }.getOrDefault(JSONObject())
            null -> JSONObject()
            else -> JSONObject()
        }
        return ParsedBridgeMessage(id = id, method = method, args = args)
    }

    fun buildReplyPayload(id: String, ok: Boolean, result: Any? = null, error: String? = null): String {
        val json = JSONObject()
        json.put("id", id)
        json.put("ok", ok)
        if (error != null) {
            json.put("error", error)
        } else {
            json.put("result", result ?: JSONObject.NULL)
        }
        return json.toString()
    }
}

object AioAuthEventBus {
    const val ACTION_SIGNED_OUT = "com.example.ACTION_AIO_SIGNED_OUT"

    private val _signOutEvents = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    val signOutEvents: SharedFlow<Long> = _signOutEvents.asSharedFlow()

    fun emitSignedOut() {
        _signOutEvents.tryEmit(System.currentTimeMillis())
    }

    suspend fun clearWebAuthData(context: Context? = null) {
        val clearWeb: () -> Unit = {
            runCatching {
                val cm = CookieManager.getInstance()
                cm.removeAllCookies(null)
                cm.flush()
            }
            runCatching {
                WebStorage.getInstance().deleteAllData()
            }
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            clearWeb()
        } else {
            withContext(Dispatchers.Main.immediate) {
                clearWeb()
            }
        }
        if (context != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.applicationContext.filesDir.listFiles()?.forEach { f ->
                        if (f.name.startsWith("google_avatar_") && f.name.endsWith(".jpg")) {
                            f.delete()
                        }
                    }
                }
            }
            runCatching {
                val intent = Intent(ACTION_SIGNED_OUT).apply {
                    setPackage(context.packageName)
                }
                context.applicationContext.sendBroadcast(intent)
            }
        }
        emitSignedOut()
    }
}
