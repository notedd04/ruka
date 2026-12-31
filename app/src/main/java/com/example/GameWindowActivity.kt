package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.AlarmClock
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Base64
import android.view.HapticFeedbackConstants
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.AioAuthEventBus
import com.example.engine.AioRepairRequest
import com.example.engine.AioSandboxVfs
import com.example.engine.AioStaticValidator
import com.example.engine.LegacyHtmlNormalizer
import com.example.engine.MediaLibraryManager
import com.example.engine.MediaPlaybackBus
import com.example.engine.MediaPlaybackService
import com.example.engine.PendingCreationFixBus
import com.example.engine.ProjectPreflightResult
import com.example.engine.ProjectWebViewLoader
import com.example.engine.WebViewBridgeSecurity
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.example.ui.components.AppInstallWizardDialog
import com.example.ui.components.ArtifactCategory
import com.example.ui.components.ArtifactClassifier
import com.example.ui.components.CreationThumbnailStore
import com.example.ui.theme.AioMobileTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

class GameWindowActivity : ComponentActivity() {

    private var activeWebView: WebView? = null
    private var defaultUserAgent: String? = null
    private var immersiveEnabled: Boolean = true
    private var currentTitle: String = "App"
    private var currentThumbPath: String = ""
    private var currentAppScope: String = "default"
    @Volatile private var currentRawHtml: String = ""
    @Volatile private var currentPreparedHtml: String = ""
    @Volatile private var currentProjectSlug: String? = null
    @Volatile private var currentProjectRevision: Int = 1
    @Volatile private var currentDeclaredPermissions: Set<String> = emptySet()
    private val sandboxVfs by lazy { AioSandboxVfs(applicationContext) }
    private val projectLoader by lazy { ProjectWebViewLoader(applicationContext, sandboxVfs) }
    private var launchIntentState by mutableStateOf<Intent?>(null)
    private var lastLoadedKey: String? = null
    private var toastSink: ((String) -> Unit)? = null
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var pendingDownloadDataUrl: String? = null
    private var customVideoView by mutableStateOf<View?>(null)
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var pageIsLight by mutableStateOf(false)
    @Volatile
    private var desktopModeFlag: Boolean = false

    private var pendingJsCallbackId: String? = null
    private var pendingFileWriteMime: String = "text/plain"
    private var pendingFileWritePayload: String = ""
    private val pendingReplyProxies = ConcurrentHashMap<String, JavaScriptReplyProxy>()

    private val sensorManager by lazy { getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    private val activeSensors = ConcurrentHashMap<String, Pair<Int, Long>>()
    private val lastSensorEmitMs = ConcurrentHashMap<String, Long>()
    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            val ev = event ?: return
            val typeKey = sensorKeyForType(ev.sensor.type) ?: return
            val now = android.os.SystemClock.uptimeMillis()
            val minInterval = activeSensors[typeKey]?.second ?: 45L
            val prev = lastSensorEmitMs[typeKey] ?: 0L
            if (now - prev < minInterval) return
            lastSensorEmitMs[typeKey] = now
            val arr = JSONArray()
            ev.values?.forEach { arr.put(it.toDouble()) }
            val js = "window.__aioOnSensorData && window.__aioOnSensorData(${JSONObject.quote(typeKey)}, $arr);"
            runOnUiThread {
                activeWebView?.evaluateJavascript(js, null)
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private fun postBridgeReply(replyProxy: JavaScriptReplyProxy?, id: String, ok: Boolean, result: Any? = null, error: String? = null) {
        if (id.isBlank()) return
        val payload = WebViewBridgeSecurity.buildReplyPayload(id = id, ok = ok, result = result, error = error)
        if (replyProxy != null) {
            runOnUiThread {
                runCatching { replyProxy.postMessage(payload) }
            }
        }
    }

    private fun resolveJsPromise(callbackId: String?, value: Any?) {
        val cid = callbackId?.takeIf { it.isNotBlank() } ?: return
        val proxy = pendingReplyProxies.remove(cid)
        if (proxy != null) {
            postBridgeReply(proxy, cid, ok = true, result = value)
            return
        }
        val literal = when (value) {
            null, JSONObject.NULL -> "null"
            is Boolean, is Number, is JSONObject, is JSONArray -> value.toString()
            else -> JSONObject.quote(value.toString())
        }
        runOnUiThread {
            activeWebView?.evaluateJavascript(
                "window.__aioResolvePromise && window.__aioResolvePromise(${JSONObject.quote(cid)}, $literal);",
                null
            )
        }
    }

    private val permissionRequestLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val cid = pendingJsCallbackId
        pendingJsCallbackId = null
        resolveJsPromise(cid, granted)
    }

    private val pickVisualMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val cid = pendingJsCallbackId
        pendingJsCallbackId = null
        if (uri == null) {
            resolveJsPromise(cid, null)
            return@registerForActivityResult
        }
        ioExecutor.execute {
            val dataUrl = encodePickedImageDataUrl(uri)
            resolveJsPromise(cid, dataUrl)
        }
    }

    private val openBridgeDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val cid = pendingJsCallbackId
        pendingJsCallbackId = null
        if (uri == null) {
            resolveJsPromise(cid, null)
            return@registerForActivityResult
        }
        ioExecutor.execute {
            val json = readBridgeDocumentJson(uri)
            resolveJsPromise(cid, json)
        }
    }

    private val saveBridgeDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val cid = pendingJsCallbackId
        pendingJsCallbackId = null
        val payload = pendingFileWritePayload
        pendingFileWritePayload = ""
        if (uri == null) {
            resolveJsPromise(cid, false)
            return@registerForActivityResult
        }
        ioExecutor.execute {
            val saved = runCatching {
                val bytes = if (payload.startsWith("data:", ignoreCase = true)) {
                    decodeDataUrlBytes(payload) ?: ByteArray(0)
                } else {
                    payload.toByteArray(Charsets.UTF_8)
                }
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) } != null
            }.getOrDefault(false)
            resolveJsPromise(cid, saved)
        }
    }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = filePathCallback
        filePathCallback = null
        if (callback == null) return@registerForActivityResult
        val data = result.data
        val clip = data?.clipData
        val singleUri = data?.data
        val uris: Array<Uri>? = when {
            result.resultCode != RESULT_OK -> null
            clip != null -> Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
            singleUri != null -> arrayOf(singleUri)
            else -> null
        }
        callback.onReceiveValue(uris)
    }

    private val createDownloadDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val dataUrl = pendingDownloadDataUrl
        pendingDownloadDataUrl = null
        if (uri == null || dataUrl.isNullOrBlank()) return@registerForActivityResult
        ioExecutor.execute {
            val saved = runCatching {
                val bytes = decodeDataUrlBytes(dataUrl) ?: return@runCatching false
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                } != null
            }.getOrDefault(false)
            runOnUiThread {
                toastSink?.invoke(if (saved) "Saved file" else "Could not save file")
            }
        }
    }

    private data class PendingWebPermissionPrompt(
        val request: PermissionRequest,
        val resources: List<String>,
        val originLabel: String
    )

    private data class PendingDownloadPrompt(
        val url: String,
        val fileName: String,
        val host: String,
        val mimeType: String?,
        val userAgent: String?
    )

    private data class PendingExternalLinkPrompt(
        val uri: Uri,
        val scheme: String
    )

    companion object {
        private const val DESKTOP_CHROME_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        private val ALLOWED_EXTERNAL_SCHEMES = setOf("http", "https", "mailto", "tel", "sms")

        private fun decodeDataUrlBytes(dataUrl: String): ByteArray? {
            val commaIdx = dataUrl.indexOf(',')
            if (commaIdx <= 0) return null
            val meta = dataUrl.substring(0, commaIdx)
            val payload = dataUrl.substring(commaIdx + 1)
            return if (meta.contains(";base64", ignoreCase = true)) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                Uri.decode(payload).toByteArray(Charsets.UTF_8)
            }
        }

        internal fun resolveBundledVendorAssetPath(uri: Uri): String? {
            val host = uri.host?.lowercase().orEmpty()
            val path = uri.path.orEmpty()
            if (host == "aio.ark.local" && (
                    path.startsWith("/vendor/three/") ||
                        path == "/vendor/muse-motion.global.js" ||
                        path == "/vendor/muse-motion.js"
                    )
            ) {
                return path.removePrefix("/")
            }
            val isCuratedCdn = host.contains("cdn.jsdelivr.net") ||
                host.contains("unpkg.com") ||
                host.contains("cdnjs.cloudflare.com") ||
                host.contains("esm.sh")
            if (!isCuratedCdn) return null
            val clean = path.substringBefore('?')
            if (path.contains("muse-motion", ignoreCase = true)) {
                return if (clean.contains(".global.", ignoreCase = true) || clean.endsWith("muse-motion.global.js", ignoreCase = true)) {
                    "vendor/muse-motion.global.js"
                } else {
                    "vendor/muse-motion.js"
                }
            }
            if (!path.contains("three", ignoreCase = true)) return null
            return when {
                clean.endsWith("/three.module.min.js") || clean.endsWith("/three.module.js") ->
                    "vendor/three/three.module.min.js"
                clean.endsWith("/three.min.js") || clean.endsWith("/three.js") ->
                    "vendor/three/three.min.js"
                clean.endsWith("/OrbitControls.js") ->
                    "vendor/three/jsm/controls/OrbitControls.js"
                clean.endsWith("/GLTFLoader.js") ->
                    "vendor/three/jsm/loaders/GLTFLoader.js"
                clean.endsWith("/BufferGeometryUtils.js") ->
                    "vendor/three/jsm/utils/BufferGeometryUtils.js"
                clean.endsWith("/EffectComposer.js") ->
                    "vendor/three/jsm/postprocessing/EffectComposer.js"
                clean.endsWith("/RenderPass.js") ->
                    "vendor/three/jsm/postprocessing/RenderPass.js"
                clean.endsWith("/Pass.js") ->
                    "vendor/three/jsm/postprocessing/Pass.js"
                clean.endsWith("/ShaderPass.js") ->
                    "vendor/three/jsm/postprocessing/ShaderPass.js"
                clean.endsWith("/MaskPass.js") ->
                    "vendor/three/jsm/postprocessing/MaskPass.js"
                clean.endsWith("/UnrealBloomPass.js") ->
                    "vendor/three/jsm/postprocessing/UnrealBloomPass.js"
                clean.endsWith("/CopyShader.js") ->
                    "vendor/three/jsm/shaders/CopyShader.js"
                clean.endsWith("/LuminosityHighPassShader.js") ->
                    "vendor/three/jsm/shaders/LuminosityHighPassShader.js"
                else -> null
            }
        }
    }

    private fun bridgePrefs(scope: String = currentAppScope) =
        getSharedPreferences("aio_creation_$scope", Context.MODE_PRIVATE)

    private fun isBridgeCapabilityAllowed(method: String): Boolean {
        val perms = currentDeclaredPermissions
        if (perms.isEmpty()) return true
        return when {
            method.startsWith("sensors") -> perms.any { it in setOf("sensors", "accelerometer", "gyroscope", "compass") }
            method.startsWith("media") -> perms.any { it in setOf("audio", "media", "music", "storage") }
            method == "notifySetAlarm" || method == "notifySetTimer" -> perms.any { it in setOf("alarm", "alarms", "notify", "notifications") }
            method == "notifyShow" -> perms.any { it in setOf("notify", "notifications") }
            method == "deviceFlashlight" -> perms.any { it in setOf("camera", "flashlight", "torch", "device") }
            method.startsWith("storage") -> perms.any { it in setOf("storage", "files", "device", "cleanup") }
            method.startsWith("apps") -> perms.any { it in setOf("apps", "permissions", "device") }
            method.startsWith("device") -> perms.any { it in setOf("device", "audio", "battery", "brightness", "camera", "flashlight", "torch") }
            method == "pickImage" || method.startsWith("files") -> perms.any { it in setOf("files", "storage", "photos", "media") }
            else -> true
        }
    }

    private fun handleWebBridgeMessage(
        rawMessage: String?,
        sourceOrigin: Uri,
        replyProxy: JavaScriptReplyProxy,
        onError: (String) -> Unit
    ) {
        if (!WebViewBridgeSecurity.isAllowedBridgeOrigin(sourceOrigin)) return
        val parsed = WebViewBridgeSecurity.parseBridgeMessage(rawMessage) ?: return
        val id = parsed.id
        val args = parsed.args
        if (!isBridgeCapabilityAllowed(parsed.method)) {
            val msg = "Capability '${parsed.method}' blocked: add permission to requires.permissions in project.aio"
            onError(msg)
            postBridgeReply(replyProxy, id, ok = false, error = msg)
            return
        }
        when (parsed.method) {
            "reportError" -> {
                val rawMsg = args.optString("message", "").trim()
                val msg = if (rawMsg.isNotEmpty() && currentRawHtml.isNotBlank() && currentPreparedHtml.isNotBlank()) {
                    Regex("""\(L(\d+)\)""").replace(rawMsg) { m ->
                        val l = m.groupValues[1].toIntOrNull() ?: return@replace m.value
                        val userLine = LegacyHtmlNormalizer.mapRuntimeLineToUserLine(currentRawHtml, currentPreparedHtml, l)
                        "(L$userLine)"
                    }
                } else rawMsg
                if (msg.isNotEmpty()) onError(msg.take(360))
                postBridgeReply(replyProxy, id, true, true)
            }
            "haptic" -> {
                val normalized = args.optString("style", "light").trim().lowercase()
                runOnUiThread { triggerNativeHaptic(normalized) }
                postBridgeReply(replyProxy, id, true, true)
            }
            "setOrientation" -> {
                val normalized = args.optString("mode", "auto").trim().lowercase()
                runOnUiThread { applyRequestedOrientation(normalized) }
                postBridgeReply(replyProxy, id, true, true)
            }
            "keepScreenOn" -> {
                val enabled = args.optBoolean("enabled", false)
                runOnUiThread {
                    if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                postBridgeReply(replyProxy, id, true, true)
            }
            "saveData" -> {
                val k = args.optString("key", "").trim()
                val v = args.optString("value", "")
                val ok = if (k.isEmpty() || k.length > 128 || v.length > 2_000_000) {
                    false
                } else {
                    runCatching {
                        bridgePrefs().edit().putString(k, v).apply()
                        true
                    }.getOrDefault(false)
                }
                postBridgeReply(replyProxy, id, true, ok)
            }
            "loadData" -> {
                val k = args.optString("key", "").trim()
                val result = if (k.isEmpty()) "" else runCatching { bridgePrefs().getString(k, "") ?: "" }.getOrDefault("")
                postBridgeReply(replyProxy, id, true, result)
            }
            "hasData" -> {
                val k = args.optString("key", "").trim()
                val result = if (k.isEmpty()) false else runCatching { bridgePrefs().contains(k) }.getOrDefault(false)
                postBridgeReply(replyProxy, id, true, result)
            }
            "removeData" -> {
                val k = args.optString("key", "").trim()
                val ok = if (k.isEmpty()) false else runCatching {
                    bridgePrefs().edit().remove(k).apply()
                    true
                }.getOrDefault(false)
                postBridgeReply(replyProxy, id, true, ok)
            }
            "listKeys" -> {
                val arr = runCatching {
                    JSONArray().apply {
                        bridgePrefs().all.keys.sorted().forEach { put(it) }
                    }
                }.getOrDefault(JSONArray())
                postBridgeReply(replyProxy, id, true, arr)
            }
            "getViewport" -> {
                val vp = runCatching { JSONObject(buildViewportJson(activeWebView)) }.getOrNull() ?: JSONObject()
                postBridgeReply(replyProxy, id, true, vp)
            }
            "toast" -> {
                val clean = args.optString("message", "").trim().take(120)
                if (clean.isNotEmpty()) runOnUiThread { toastSink?.invoke(clean) }
                postBridgeReply(replyProxy, id, true, clean.isNotEmpty())
            }
            "share" -> {
                val body = args.optString("text", "").trim()
                val subject = args.optString("title", "").trim().ifBlank { currentTitle }
                if (body.isNotEmpty()) {
                    runOnUiThread {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, subject)
                            putExtra(Intent.EXTRA_TEXT, body)
                        }
                        runCatching { startActivity(Intent.createChooser(sendIntent, "Share $subject")) }
                    }
                }
                postBridgeReply(replyProxy, id, true, body.isNotEmpty())
            }
            "receiveBlobDownload" -> {
                val data = args.optString("dataUrl", "").trim()
                val safeName = args.optString("filename", "").trim().ifBlank { "aio_export.bin" }
                if (data.startsWith("data:", ignoreCase = true)) {
                    runOnUiThread {
                        pendingDownloadDataUrl = data
                        runCatching { createDownloadDocumentLauncher.launch(safeName) }
                            .onFailure {
                                pendingDownloadDataUrl = null
                                toastSink?.invoke("Download unavailable")
                            }
                    }
                }
                postBridgeReply(replyProxy, id, true, data.startsWith("data:", ignoreCase = true))
            }
            "close" -> {
                postBridgeReply(replyProxy, id, true, true)
                runOnUiThread { finish() }
            }
            "printDocument" -> {
                val jobName = args.optString("title", "").trim().ifBlank { currentTitle.ifBlank { "AIO Document" } }
                runOnUiThread {
                    val wv = activeWebView
                    val pm = getSystemService(Context.PRINT_SERVICE) as? PrintManager
                    if (wv != null && pm != null) {
                        val printed = runCatching {
                            val adapter = wv.createPrintDocumentAdapter(jobName)
                            pm.print(jobName, adapter, PrintAttributes.Builder().build())
                            true
                        }.getOrDefault(false)
                        postBridgeReply(replyProxy, id, true, printed)
                    } else {
                        postBridgeReply(replyProxy, id, true, false)
                    }
                }
            }
            "mediaScanLibrary" -> {
                ioExecutor.execute {
                    val json = MediaLibraryManager.scanDeviceAudioJson(this@GameWindowActivity)
                    val parsedJson = runCatching { JSONObject(json) }.getOrNull() ?: JSONObject()
                    postBridgeReply(replyProxy, id, true, parsedJson)
                }
            }
            "mediaSearchOnline" -> {
                val q = args.optString("query", "")
                ioExecutor.execute {
                    val jamendoKey = runCatching {
                        com.example.core.AioContainer.getInstance(this@GameWindowActivity).keyVault
                            .getKey(com.example.core.security.SecretProviderKey.JAMENDO)
                    }.getOrDefault("")
                    val json = MediaLibraryManager.searchOnlineTracksJson(q, jamendoKey)
                    val parsedJson = runCatching { JSONObject(json) }.getOrNull() ?: JSONObject()
                    postBridgeReply(replyProxy, id, true, parsedJson)
                }
            }
            "mediaGetLyrics" -> {
                val t = args.optString("title", "")
                val a = args.optString("artist", "")
                ioExecutor.execute {
                    val json = MediaLibraryManager.resolveLyricsJson(t, a)
                    val parsedJson = runCatching { JSONObject(json) }.getOrNull() ?: JSONObject()
                    postBridgeReply(replyProxy, id, true, parsedJson)
                }
            }
            "mediaHasPermission" -> {
                postBridgeReply(replyProxy, id, true, MediaLibraryManager.hasAudioPermission(this@GameWindowActivity))
            }
            "mediaRequestPermission" -> {
                val perm = MediaLibraryManager.audioReadPermission()
                if (id.isNotBlank()) pendingReplyProxies[id] = replyProxy
                requestRuntimePermissionForJs(perm, id)
            }
            "mediaSetQueueAndPlay" -> {
                val q = args.optString("queueJson", "")
                val startIdx = args.optInt("startIndex", 0)
                if (q.isNotBlank()) {
                    runOnUiThread { MediaPlaybackService.setQueueAndPlay(this@GameWindowActivity, q, startIdx) }
                }
                postBridgeReply(replyProxy, id, true, q.isNotBlank())
            }
            "mediaTogglePlayPause" -> {
                runOnUiThread { MediaPlaybackService.sendAction(this@GameWindowActivity, MediaPlaybackService.ACTION_PLAY_PAUSE) }
                postBridgeReply(replyProxy, id, true, true)
            }
            "mediaPause" -> {
                runOnUiThread { MediaPlaybackService.sendAction(this@GameWindowActivity, MediaPlaybackService.ACTION_PAUSE) }
                postBridgeReply(replyProxy, id, true, true)
            }
            "mediaResume" -> {
                runOnUiThread { MediaPlaybackService.sendAction(this@GameWindowActivity, MediaPlaybackService.ACTION_RESUME) }
                postBridgeReply(replyProxy, id, true, true)
            }
            "mediaNext" -> {
                runOnUiThread { MediaPlaybackService.sendAction(this@GameWindowActivity, MediaPlaybackService.ACTION_NEXT) }
                postBridgeReply(replyProxy, id, true, true)
            }
            "mediaPrev" -> {
                runOnUiThread { MediaPlaybackService.sendAction(this@GameWindowActivity, MediaPlaybackService.ACTION_PREV) }
                postBridgeReply(replyProxy, id, true, true)
            }
            "mediaSeekTo" -> {
                val posMs = args.optLong("positionMs", 0L)
                runOnUiThread { MediaPlaybackService.seekTo(this@GameWindowActivity, posMs) }
                postBridgeReply(replyProxy, id, true, true)
            }
            "mediaSetShuffle" -> {
                val enabled = args.optBoolean("enabled", false)
                runOnUiThread { MediaPlaybackService.setShuffle(this@GameWindowActivity, enabled) }
                postBridgeReply(replyProxy, id, true, true)
            }
            "mediaSetRepeat" -> {
                val mode = args.optString("mode", "off")
                runOnUiThread { MediaPlaybackService.setRepeat(this@GameWindowActivity, mode) }
                postBridgeReply(replyProxy, id, true, true)
            }
            "mediaGetState" -> {
                val stateJson = runCatching { JSONObject(MediaPlaybackBus.state.value.toJsonString()) }.getOrNull() ?: JSONObject()
                postBridgeReply(replyProxy, id, true, stateJson)
            }
            "sensorsStart" -> {
                val key = args.optString("type", "").trim().lowercase()
                val intervalMs = args.optInt("intervalMs", 50)
                val androidType = sensorTypeForKey(key)
                val mgr = sensorManager
                val sensor = if (androidType != null) mgr?.getDefaultSensor(androidType) else null
                val ok = if (androidType != null && mgr != null && sensor != null) {
                    val clampedMs = intervalMs.coerceIn(16, 2000).toLong()
                    activeSensors[key] = androidType to clampedMs
                    runOnUiThread {
                        mgr.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_GAME)
                    }
                    true
                } else false
                postBridgeReply(replyProxy, id, true, ok)
            }
            "sensorsStop" -> {
                val key = args.optString("type", "all").trim().lowercase()
                if (key.isBlank() || key == "all") {
                    activeSensors.clear()
                    runOnUiThread { sensorManager?.unregisterListener(sensorListener) }
                } else {
                    val removed = activeSensors.remove(key)
                    val mgr = sensorManager
                    val sensor = removed?.let { mgr?.getDefaultSensor(it.first) }
                    if (mgr != null && sensor != null) {
                        runOnUiThread { mgr.unregisterListener(sensorListener, sensor) }
                    }
                }
                postBridgeReply(replyProxy, id, true, true)
            }
            "deviceFlashlight" -> {
                val enabled = args.optBoolean("enabled", false)
                val ok = runCatching {
                    val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return@runCatching false
                    val camId = cm.cameraIdList.firstOrNull { cid ->
                        cm.getCameraCharacteristics(cid).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                    } ?: return@runCatching false
                    cm.setTorchMode(camId, enabled)
                    true
                }.getOrDefault(false)
                postBridgeReply(replyProxy, id, true, ok)
            }
            "deviceAdjustVolume" -> {
                val direction = args.optString("direction", "up").trim().lowercase()
                val level = runCatching {
                    val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@runCatching -1
                    when (direction) {
                        "up" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                        "down" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                        "mute" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                        "unmute" -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                    }
                    am.getStreamVolume(AudioManager.STREAM_MUSIC)
                }.getOrDefault(-1)
                postBridgeReply(replyProxy, id, true, level)
            }
            "deviceGetDiagnostics" -> {
                val diag = runCatching { JSONObject(buildDeviceDiagnosticsJson()) }.getOrNull() ?: JSONObject()
                postBridgeReply(replyProxy, id, true, diag)
            }
            "deviceGetBattery" -> {
                postBridgeReply(replyProxy, id, true, buildBatteryInfoJson())
            }
            "deviceGetVolume" -> {
                val vol = runCatching {
                    val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@runCatching JSONObject()
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                    JSONObject()
                        .put("current", cur)
                        .put("max", max)
                        .put("percent", ((cur * 100f) / max).roundToInt())
                        .put("muted", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) am.isStreamMute(AudioManager.STREAM_MUSIC) else cur == 0)
                }.getOrDefault(JSONObject())
                postBridgeReply(replyProxy, id, true, vol)
            }
            "deviceSetVolume" -> {
                val pct = args.optInt("percent", -1)
                val out = runCatching {
                    val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@runCatching -1
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    if (pct < 0) {
                        return@runCatching ((am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f) / max).roundToInt()
                    }
                    val target = ((pct.coerceIn(0, 100) / 100f) * max).roundToInt().coerceIn(0, max)
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    ((target * 100f) / max).roundToInt()
                }.getOrDefault(-1)
                postBridgeReply(replyProxy, id, true, out)
            }
            "deviceGetBrightness" -> {
                var cur = -1f
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    cur = window.attributes.screenBrightness
                } else {
                    val latch = java.util.concurrent.CountDownLatch(1)
                    runOnUiThread {
                        cur = runCatching { window.attributes.screenBrightness }.getOrDefault(-1f)
                        latch.countDown()
                    }
                    runCatching { latch.await(400L, java.util.concurrent.TimeUnit.MILLISECONDS) }
                }
                val sys = runCatching {
                    Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
                }.getOrDefault(0.5f)
                val out = JSONObject()
                    .put("windowLevel", if (cur >= 0f) cur.toDouble() else JSONObject.NULL)
                    .put("systemLevel", sys.coerceIn(0f, 1f).toDouble())
                    .put("isAutoWindow", cur < 0f)
                postBridgeReply(replyProxy, id, true, out)
            }
            "deviceSetBrightness" -> {
                val raw = args.optDouble("level", -1.0).toFloat()
                runOnUiThread {
                    val lp = window.attributes
                    lp.screenBrightness = if (raw < 0f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else raw.coerceIn(0.05f, 1f)
                    window.attributes = lp
                }
                postBridgeReply(replyProxy, id, true, if (raw < 0f) -1.0 else raw.coerceIn(0.05f, 1f).toDouble())
            }
            "storageGetStats" -> {
                postBridgeReply(replyProxy, id, true, buildStorageStatsJson())
            }
            "storageClearAppCache" -> {
                postBridgeReply(replyProxy, id, true, clearOwnAppCacheJson())
            }
            "storageOpenSystemStorage" -> {
                runOnUiThread {
                    val opened = runCatching {
                        startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                    }.isSuccess
                    if (!opened) runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
                }
                postBridgeReply(replyProxy, id, true, true)
            }
            "appsListInstalled" -> {
                postBridgeReply(replyProxy, id, true, buildInstalledAppsJson())
            }
            "appsGetPermissions" -> {
                val pkg = args.optString("packageName", "").trim()
                postBridgeReply(replyProxy, id, true, buildAppPermissionsJson(pkg))
            }
            "appsOpenSettings" -> {
                val pkg = args.optString("packageName", "").trim().ifBlank { packageName }
                runOnUiThread {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", pkg, null)
                    }
                    runCatching { startActivity(intent) }
                }
                postBridgeReply(replyProxy, id, true, true)
            }
            "notifyShow" -> {
                val t = args.optString("title", "").trim().ifBlank { currentTitle }
                val b = args.optString("body", "").trim()
                val allowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.checkSelfPermission(this@GameWindowActivity, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                } else true
                if (allowed) runOnUiThread { postAppNotification(t, b) }
                postBridgeReply(replyProxy, id, true, allowed)
            }
            "notifySetAlarm" -> {
                val hour = args.optInt("hour", 7)
                val minute = args.optInt("minute", 0)
                val label = args.optString("label", "").ifBlank { currentTitle }
                runOnUiThread {
                    val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                        putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                        putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                        putExtra(AlarmClock.EXTRA_MESSAGE, label)
                        putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    }
                    runCatching { startActivity(intent) }
                }
                postBridgeReply(replyProxy, id, true, true)
            }
            "notifySetTimer" -> {
                val seconds = args.optInt("seconds", 60)
                val label = args.optString("label", "").ifBlank { currentTitle }
                runOnUiThread {
                    val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                        putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceIn(1, 86400))
                        putExtra(AlarmClock.EXTRA_MESSAGE, label)
                        putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    }
                    runCatching { startActivity(intent) }
                }
                postBridgeReply(replyProxy, id, true, true)
            }
            "pickImage" -> {
                if (id.isNotBlank()) pendingReplyProxies[id] = replyProxy
                runOnUiThread {
                    pendingJsCallbackId = id
                    runCatching {
                        pickVisualMediaLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }.onFailure {
                        pendingJsCallbackId = null
                        resolveJsPromise(id, null)
                    }
                }
            }
            "filesSave" -> {
                val cleanName = args.optString("filename", "").trim().ifBlank { "export.txt" }
                pendingFileWriteMime = args.optString("mime", "").trim().ifBlank { "text/plain" }
                pendingFileWritePayload = args.optString("content", "")
                if (id.isNotBlank()) pendingReplyProxies[id] = replyProxy
                runOnUiThread {
                    pendingJsCallbackId = id
                    runCatching { saveBridgeDocumentLauncher.launch(cleanName) }
                        .onFailure {
                            pendingJsCallbackId = null
                            resolveJsPromise(id, false)
                        }
                }
            }
            "filesOpen" -> {
                val m = args.optString("acceptMime", args.optString("accept", "")).trim().ifBlank { "*/*" }
                if (id.isNotBlank()) pendingReplyProxies[id] = replyProxy
                runOnUiThread {
                    pendingJsCallbackId = id
                    runCatching { openBridgeDocumentLauncher.launch(arrayOf(m)) }
                        .onFailure {
                            pendingJsCallbackId = null
                            resolveJsPromise(id, null)
                        }
                }
            }
            "clipboardCopy" -> {
                val t = args.optString("text", "")
                runOnUiThread {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return@runOnUiThread
                    cm.setPrimaryClip(ClipData.newPlainText(currentTitle, t))
                }
                postBridgeReply(replyProxy, id, true, true)
            }
            "clipboardRead" -> {
                val txt = runCatching {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return@runCatching ""
                    cm.primaryClip?.getItemAt(0)?.coerceToText(this@GameWindowActivity)?.toString().orEmpty()
                }.getOrDefault("")
                postBridgeReply(replyProxy, id, true, txt)
            }
            "requestPermission" -> {
                val rawPerm = args.optString("permission", "")
                val perm = resolvePermissionAlias(rawPerm)
                if (perm == null) {
                    postBridgeReply(replyProxy, id, true, false)
                } else {
                    if (id.isNotBlank()) pendingReplyProxies[id] = replyProxy
                    requestRuntimePermissionForJs(perm, id)
                }
            }
            else -> {
                postBridgeReply(replyProxy, id, ok = false, error = "Unsupported bridge method: ${parsed.method}")
            }
        }
    }

    private fun resolvePermissionAlias(raw: String): String? = when (raw.trim().lowercase()) {
        "audio", "music", "media_audio" -> MediaLibraryManager.audioReadPermission()
        "camera" -> Manifest.permission.CAMERA
        "mic", "microphone", "record_audio" -> Manifest.permission.RECORD_AUDIO
        "notifications", "post_notifications" ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.POST_NOTIFICATIONS else null
        else -> raw.trim().takeIf { it.startsWith("android.permission.") }
    }

    private fun requestRuntimePermissionForJs(permission: String, cbId: String?) {
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            resolveJsPromise(cbId, true)
            return
        }
        runOnUiThread {
            pendingJsCallbackId = cbId
            runCatching { permissionRequestLauncher.launch(permission) }
                .onFailure {
                    pendingJsCallbackId = null
                    resolveJsPromise(cbId, false)
                }
        }
    }

    private fun sensorTypeForKey(key: String): Int? = when (key) {
        "accelerometer", "accel" -> Sensor.TYPE_ACCELEROMETER
        "gyroscope", "gyro" -> Sensor.TYPE_GYROSCOPE
        "magnetometer", "compass", "mag" -> Sensor.TYPE_MAGNETIC_FIELD
        "light", "lux" -> Sensor.TYPE_LIGHT
        "pressure", "barometer" -> Sensor.TYPE_PRESSURE
        "step_counter", "steps" -> Sensor.TYPE_STEP_COUNTER
        "linear_acceleration", "linear" -> Sensor.TYPE_LINEAR_ACCELERATION
        else -> null
    }

    private fun sensorKeyForType(type: Int): String? = when (type) {
        Sensor.TYPE_ACCELEROMETER -> "accelerometer"
        Sensor.TYPE_GYROSCOPE -> "gyroscope"
        Sensor.TYPE_MAGNETIC_FIELD -> "magnetometer"
        Sensor.TYPE_LIGHT -> "light"
        Sensor.TYPE_PRESSURE -> "pressure"
        Sensor.TYPE_STEP_COUNTER -> "step_counter"
        Sensor.TYPE_LINEAR_ACCELERATION -> "linear_acceleration"
        else -> null
    }

    private fun encodePickedImageDataUrl(uri: Uri): String? = runCatching {
        val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
        var sample = 1
        while (opts.outWidth / sample > 1280 || opts.outHeight / sample > 1280) {
            sample *= 2
        }
        val decOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decOpts) ?: return@runCatching null
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 84, out)
        bmp.recycle()
        "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()

    private fun readBridgeDocumentJson(uri: Uri): JSONObject? = runCatching {
        val mime = contentResolver.getType(uri).orEmpty()
        var name = "document"
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) name = c.getString(0) ?: name
        }
        val maxBytes = 12 * 1024 * 1024
        var truncated = false
        val bytes = contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(32 * 1024)
            var total = 0
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                val allowed = minOf(n, maxBytes - total)
                if (allowed > 0) {
                    out.write(chunk, 0, allowed)
                    total += allowed
                }
                if (total >= maxBytes) {
                    truncated = true
                    break
                }
            }
            out.toByteArray()
        } ?: ByteArray(0)
        val isText = mime.startsWith("text/") || mime.contains("json") || mime.contains("xml") ||
            name.endsWith(".txt", true) || name.endsWith(".json", true) || name.endsWith(".md", true) ||
            name.endsWith(".csv", true) || name.endsWith(".svg", true)
        JSONObject()
            .put("name", name)
            .put("mime", mime)
            .put("size", bytes.size)
            .put("truncated", truncated)
            .put("text", if (isText) String(bytes, Charsets.UTF_8) else JSONObject.NULL)
            .put("dataUrl", "data:${mime.ifBlank { "application/octet-stream" }};base64," + Base64.encodeToString(bytes, Base64.NO_WRAP))
    }.getOrNull()

    private fun buildDeviceDiagnosticsJson(): String {
        val batStatus = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
        val pct = if (level >= 0) ((level * 100f) / scale).roundToInt() else -1
        val status = batStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val netType = when {
            caps == null -> "offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            else -> "online"
        }
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        return JSONObject()
            .put("batteryPct", pct)
            .put("isCharging", charging)
            .put("networkType", netType)
            .put("model", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            .put("sdkInt", Build.VERSION.SDK_INT)
            .put("availableMemMb", mi.availMem / (1024L * 1024L))
            .toString()
    }

    private fun buildBatteryInfoJson(): JSONObject {
        val batStatus = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
        val pct = if (level >= 0) ((level * 100f) / scale).roundToInt() else -1
        val status = batStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val voltageMv = batStatus?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val health = when (batStatus?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "over_voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "cold"
            else -> "unknown"
        }
        val plugged = when (batStatus?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) {
            BatteryManager.BATTERY_PLUGGED_AC -> "ac"
            BatteryManager.BATTERY_PLUGGED_USB -> "usb"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
            else -> "none"
        }
        return JSONObject()
            .put("percent", pct)
            .put("isCharging", charging)
            .put("plugged", plugged)
            .put("temperatureC", tempTenths / 10.0)
            .put("voltageMv", voltageMv)
            .put("health", health)
            .put("technology", batStatus?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "unknown")
    }

    private fun dirSizeBytes(dir: java.io.File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    private fun isSafeExternalCacheAvailable(): Boolean =
        runCatching { Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED }.getOrDefault(false)

    private fun isProtectedCacheChild(name: String): Boolean {
        val lower = name.lowercase()
        return lower.contains("webview") || lower.contains("chromium") || lower.contains("gpu") || lower == "http"
    }

    private fun buildStorageStatsJson(): JSONObject {
        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val total = stat?.totalBytes ?: 0L
        val available = stat?.availableBytes ?: 0L
        val used = (total - available).coerceAtLeast(0L)
        val internalCache = dirSizeBytes(cacheDir)
        val externalCache = if (isSafeExternalCacheAvailable()) dirSizeBytes(externalCacheDir) else 0L
        val appFiles = dirSizeBytes(filesDir)
        return JSONObject()
            .put("totalBytes", total)
            .put("availableBytes", available)
            .put("usedBytes", used)
            .put("usedPercent", if (total > 0L) ((used * 100.0) / total).roundToInt() else 0)
            .put("appCacheBytes", internalCache + externalCache)
            .put("internalCacheBytes", internalCache)
            .put("externalCacheBytes", externalCache)
            .put("appFilesBytes", appFiles)
            .put("cleanupScope", "app_owned_cache")
    }

    private fun clearOwnAppCacheJson(): JSONObject {
        val extAvailable = isSafeExternalCacheAvailable()
        val before = dirSizeBytes(cacheDir) + if (extAvailable) dirSizeBytes(externalCacheDir) else 0L
        runCatching {
            cacheDir.listFiles()?.forEach { child ->
                if (!isProtectedCacheChild(child.name)) {
                    child.deleteRecursively()
                }
            }
            if (extAvailable) {
                externalCacheDir?.listFiles()?.forEach { child ->
                    if (!isProtectedCacheChild(child.name)) {
                        child.deleteRecursively()
                    }
                }
            }
        }
        val after = dirSizeBytes(cacheDir) + if (extAvailable) dirSizeBytes(externalCacheDir) else 0L
        return JSONObject()
            .put("freedBytes", (before - after).coerceAtLeast(0L))
            .put("remainingCacheBytes", after)
            .put("cleanupScope", "app_owned_cache")
    }

    private fun buildInstalledAppsJson(): org.json.JSONArray {
        val out = org.json.JSONArray()
        val pm = packageManager
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(launchIntent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launchIntent, 0)
            }
        }.getOrDefault(emptyList())
        val seen = linkedSetOf<String>()
        resolved.take(80).forEach { ri ->
            val pkg = ri.activityInfo?.packageName ?: return@forEach
            if (!seen.add(pkg)) return@forEach
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
            val info = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
                }
            }.getOrNull()
            val req = info?.requestedPermissions
            val flags = info?.requestedPermissionsFlags
            val reqCount = req?.size ?: 0
            var grantedCount = 0
            if (req != null && flags != null) {
                for (i in req.indices) {
                    if (i < flags.size && (flags[i] and android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) {
                        grantedCount++
                    }
                }
            }
            out.put(
                JSONObject()
                    .put("label", label)
                    .put("packageName", pkg)
                    .put("versionName", info?.versionName ?: "")
                    .put("targetSdk", info?.applicationInfo?.targetSdkVersion ?: 0)
                    .put("requestedPermissionCount", reqCount)
                    .put("grantedPermissionCount", grantedCount)
            )
        }
        return out
    }

    private fun buildAppPermissionsJson(pkg: String): JSONObject {
        val targetPkg = pkg.ifBlank { packageName }
        val pm = packageManager
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(targetPkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(targetPkg, PackageManager.GET_PERMISSIONS)
            }
        }.getOrNull() ?: return JSONObject().put("packageName", targetPkg).put("error", "Package not visible via launcher queries")
        val permsArr = org.json.JSONArray()
        val req = info.requestedPermissions
        val flags = info.requestedPermissionsFlags
        if (req != null) {
            req.forEachIndexed { idx, perm ->
                val granted = flags != null && idx < flags.size &&
                    (flags[idx] and android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
                permsArr.put(
                    JSONObject()
                        .put("name", perm)
                        .put("shortName", perm.substringAfterLast('.'))
                        .put("granted", granted)
                )
            }
        }
        return JSONObject()
            .put("packageName", targetPkg)
            .put("versionName", info.versionName ?: "")
            .put("targetSdk", info.applicationInfo?.targetSdkVersion ?: 0)
            .put("permissions", permsArr)
    }

    private fun postAppNotification(title: String, body: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val chId = "aio_app_alerts"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(chId) == null) {
            nm.createNotificationChannel(
                NotificationChannel(chId, "AIO Created App Alerts", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val notif = NotificationCompat.Builder(this, chId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify((title.hashCode() and 0x7FFF) + 5000, notif) }
    }

    private fun triggerNativeHaptic(style: String) {
        runCatching {
            val durationMs = when (style) {
                "tick", "selection" -> 10L
                "light" -> 16L
                "medium", "impact" -> 30L
                "heavy" -> 48L
                "success" -> 24L
                "warning" -> 36L
                "error" -> 58L
                else -> style.toLongOrNull()?.coerceIn(8L, 180L) ?: 18L
            }
            val amplitude = when (style) {
                "tick", "selection" -> 45
                "light" -> 75
                "medium", "impact" -> 145
                "heavy", "error" -> 230
                "success" -> 130
                "warning" -> 185
                else -> VibrationEffect.DEFAULT_AMPLITUDE
            }
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val effect = when (style) {
                        "success" -> VibrationEffect.createWaveform(longArrayOf(0, 16, 40, 26), intArrayOf(0, 110, 0, 180), -1)
                        "error" -> VibrationEffect.createWaveform(longArrayOf(0, 28, 36, 42), intArrayOf(0, 200, 0, 230), -1)
                        else -> VibrationEffect.createOneShot(durationMs, amplitude)
                    }
                    vibrator.vibrate(effect)
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(durationMs)
                }
                return
            }
            val flag = when (style) {
                "heavy", "error" -> HapticFeedbackConstants.LONG_PRESS
                else -> HapticFeedbackConstants.CLOCK_TICK
            }
            activeWebView?.performHapticFeedback(flag)
        }
    }

    private fun applyRequestedOrientation(mode: String) {
        requestedOrientation = when (mode.trim().lowercase()) {
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun extractDeclaredOrientation(html: String): String? {
        if (html.isBlank()) return null
        val match = Regex(
            """<meta[^>]*name\s*=\s*["']aio-orientation["'][^>]*content\s*=\s*["'](landscape|portrait|auto)["']""",
            RegexOption.IGNORE_CASE
        ).find(html) ?: Regex(
            """<meta[^>]*content\s*=\s*["'](landscape|portrait|auto)["'][^>]*name\s*=\s*["']aio-orientation["']""",
            RegexOption.IGNORE_CASE
        ).find(html)
        return match?.groupValues?.getOrNull(1)?.lowercase()
    }

    private fun buildViewportJson(webView: WebView?): String {
        val dm = resources.displayMetrics
        val dpr = dm.density.coerceAtLeast(1f)
        val pxW = (webView?.width?.takeIf { it > 0 } ?: dm.widthPixels)
        val pxH = (webView?.height?.takeIf { it > 0 } ?: dm.heightPixels)
        val rawCssW = (pxW / dpr).roundToInt().coerceAtLeast(1)
        val rawCssH = (pxH / dpr).roundToInt().coerceAtLeast(1)
        val cssW = if (desktopModeFlag) 1120 else rawCssW
        val cssH = if (desktopModeFlag) {
            ((pxH.toFloat() / pxW.coerceAtLeast(1).toFloat()) * 1120f).roundToInt().coerceAtLeast(640)
        } else {
            rawCssH
        }
        val orientation = if (cssW >= cssH) "landscape" else "portrait"
        var safeTop = 0
        var safeBottom = 0
        if (webView != null) {
            val rootInsets = ViewCompat.getRootWindowInsets(webView)
            val cutoutInsets = rootInsets?.getInsets(WindowInsetsCompat.Type.displayCutout())
            val systemInsets = rootInsets?.getInsets(WindowInsetsCompat.Type.systemBars())
            val statusVisible = !immersiveEnabled ||
                (rootInsets?.isVisible(WindowInsetsCompat.Type.statusBars()) == true)
            val navVisible = !immersiveEnabled ||
                (rootInsets?.isVisible(WindowInsetsCompat.Type.navigationBars()) == true)
            val topPx = maxOf(
                cutoutInsets?.top ?: 0,
                if (statusVisible) (systemInsets?.top ?: 0) else 0
            )
            val bottomPx = maxOf(
                cutoutInsets?.bottom ?: 0,
                if (navVisible) (systemInsets?.bottom ?: 0) else 0
            )
            safeTop = (topPx / dpr).roundToInt().coerceAtLeast(0)
            safeBottom = (bottomPx / dpr).roundToInt().coerceAtLeast(0)
        }
        return JSONObject()
            .put("width", cssW)
            .put("height", cssH)
            .put("dpr", dpr.toDouble())
            .put("orientation", orientation)
            .put("safeTop", safeTop)
            .put("safeBottom", safeBottom)
            .toString()
    }

    private fun buildDesktopViewportJs(webView: WebView, useDesktop: Boolean): String {
        val dm = resources.displayMetrics
        val dpr = dm.density.coerceAtLeast(1f)
        val pxW = (webView.width.takeIf { it > 0 } ?: dm.widthPixels)
        val cssW = (pxW / dpr).coerceAtLeast(320f)
        val fitScale = (cssW / 1120f).coerceIn(0.25f, 1.0f)
        val scaleStr = String.format(java.util.Locale.US, "%.4f", fitScale)
        return if (useDesktop) {
            """
            (function(){
              try {
                document.documentElement.style.zoom = '';
                var m = document.querySelector('meta[name=viewport]');
                if (!m) { m = document.createElement('meta'); m.name = 'viewport'; document.head.appendChild(m); }
                m.setAttribute('content', 'width=1120, initial-scale=$scaleStr, minimum-scale=$scaleStr, maximum-scale=3.0, viewport-fit=cover');
                var st = document.getElementById('aio-desktop-width-fix');
                if (!st) { st = document.createElement('style'); st.id = 'aio-desktop-width-fix'; document.head.appendChild(st); }
                st.textContent = 'html{width:1120px!important;min-width:1120px!important;max-width:none!important;overflow-x:hidden!important;} body{width:1120px!important;min-width:1120px!important;max-width:none!important;margin:0!important;box-sizing:border-box!important;overflow-x:hidden!important;}';
                window.scrollTo(0, 0);
              } catch(_) {}
            })();
            """.trimIndent()
        } else {
            """
            (function(){
              try {
                document.documentElement.style.zoom = '';
                var st = document.getElementById('aio-desktop-width-fix');
                if (st) st.remove();
                var m = document.querySelector('meta[name=viewport]');
                if (!m) { m = document.createElement('meta'); m.name = 'viewport'; document.head.appendChild(m); }
                m.setAttribute('content', 'width=device-width, initial-scale=1, viewport-fit=cover');
                window.scrollTo(0, 0);
              } catch(_) {}
            })();
            """.trimIndent()
        }
    }

    private fun pushNativeViewportToWebView(webView: WebView?) {
        val wv = webView ?: return
        if (wv.width <= 0 || wv.height <= 0) return
        val json = buildViewportJson(wv)
        val js = """
            (function(){
              try {
                var vp = $json;
                window.__AIO_VIEWPORT__ = vp;
                var r = document.documentElement;
                if (r) {
                  r.style.setProperty('--aio-vw', vp.width + 'px');
                  r.style.setProperty('--aio-vh', vp.height + 'px');
                  r.style.setProperty('--aio-dpr', String(vp.dpr));
                  r.style.setProperty('--aio-safe-top', vp.safeTop + 'px');
                  r.style.setProperty('--aio-safe-bottom', vp.safeBottom + 'px');
                }
                if (typeof window.__aioHealLayout === 'function') window.__aioHealLayout();
                window.dispatchEvent(new Event('resize'));
                window.dispatchEvent(new CustomEvent('aio-viewport', { detail: vp }));
              } catch(_) {}
            })();
        """.trimIndent()
        wv.evaluateJavascript(js, null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        currentTitle = intent.getStringExtra("EXTRA_GAME_TITLE")?.ifBlank { "App" } ?: "App"
        val thumbPath = intent.getStringExtra("EXTRA_THUMB_PATH").orEmpty()
        applyTaskDescription(
            title = currentTitle,
            bitmap = if (thumbPath.isNotEmpty() && File(thumbPath).exists()) {
                runCatching { BitmapFactory.decodeFile(thumbPath) }.getOrNull()
            } else null
        )
        launchIntentState = intent
    }

    private fun loadWhenSized(
        webView: WebView,
        isRemoteUrl: Boolean,
        gamePath: String,
        preparedHtml: String,
        loadKey: String,
        projectOriginUrl: String? = null
    ) {
        val dispatchLoad = {
            if (!isFinishing && !isDestroyed) {
                lastLoadedKey = loadKey
                when {
                    isRemoteUrl -> webView.loadUrl(gamePath)
                    !projectOriginUrl.isNullOrBlank() -> webView.loadUrl(projectOriginUrl)
                    else -> {
                        // Use local HTTPS origin so localStorage, ES modules, WebGL2, and Audio work cleanly
                        webView.loadDataWithBaseURL(
                            LegacyHtmlNormalizer.LEGACY_ORIGIN_BASE_URL,
                            preparedHtml,
                            "text/html",
                            "utf-8",
                            null
                        )
                    }
                }
            }
        }
        if (webView.width > 0 && webView.height > 0) {
            dispatchLoad()
        } else {
            webView.doOnLayout { dispatchLoad() }
        }
    }

    private fun sendFixToChatAndClose(
        gameTitle: String,
        errors: List<String>,
        sourceFile: String = "index.html",
        rawSource: String = "",
        logs: List<String> = emptyList()
    ) {
        val cleanErrors = errors.filter { it.isNotBlank() }.distinct().take(8)
        val firstErr = cleanErrors.firstOrNull().orEmpty()
        val mapped = if (rawSource.isNotBlank() && firstErr.isNotBlank()) {
            AioStaticValidator.mapErrorToSymbol(
                filePath = sourceFile.ifBlank { "index.html" },
                rawContent = rawSource,
                errorText = firstErr,
                radius = 6
            )
        } else null

        val repairReq = AioRepairRequest(
            title = gameTitle,
            sourceFile = sourceFile.ifBlank { "index.html" },
            errors = cleanErrors.ifEmpty { listOf("Runtime error or unresponsive startup screen") },
            lineNumber = mapped?.lineNumber,
            symbolName = mapped?.symbolName,
            codeSnippet = mapped?.snippet.orEmpty(),
            stackTrace = logs.takeLast(12).joinToString("\n")
        )
        PendingCreationFixBus.enqueueStructured(repairReq)
        runCatching {
            val backIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(backIntent)
        }
        finish()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureFullscreenWindow(hideSystemBars = true)
        launchIntentState = intent

        val initialTitle = intent.getStringExtra("EXTRA_GAME_TITLE")?.ifBlank { "App" } ?: "App"
        val initialThumbPath = intent.getStringExtra("EXTRA_THUMB_PATH").orEmpty()
        currentTitle = initialTitle

        // Present as an independent native app entry in Android Recents
        applyTaskDescription(
            title = initialTitle,
            bitmap = if (initialThumbPath.isNotEmpty() && File(initialThumbPath).exists()) {
                runCatching { BitmapFactory.decodeFile(initialThumbPath) }.getOrNull()
            } else null
        )

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            val prefs by remember {
                com.example.core.AioContainer.getInstance(applicationContext).preferencesStore.preferences
            }.collectAsStateWithLifecycle(com.example.data.local.AppPreferences())
            AioMobileTheme(
                themePreference = prefs.themePreference,
                themeProfile = prefs.themeProfile,
                iconCostume = prefs.iconCostume,
                moreVisualsEnabled = prefs.extendedVisuals,
                dynamicColor = prefs.dynamicColor,
                useGoogleAvatarAccent = prefs.useGoogleAvatarAccent,
                avatarAccentPrimaryArgb = prefs.avatarAccentPrimaryArgb,
                avatarAccentSecondaryArgb = prefs.avatarAccentSecondaryArgb,
                customWallpaperPrimaryArgb = prefs.customWallpaperPrimaryArgb,
                customWallpaperSecondaryArgb = prefs.customWallpaperSecondaryArgb
            ) {
                val activeIntent = launchIntentState ?: intent
                val gamePath = activeIntent.getStringExtra("EXTRA_GAME_PATH") ?: ""
                val explicitProjectId = activeIntent.getStringExtra("EXTRA_PROJECT_ID").orEmpty()
                val gameTitle = activeIntent.getStringExtra("EXTRA_GAME_TITLE")?.ifBlank { "App" } ?: "App"
                val thumbPath = activeIntent.getStringExtra("EXTRA_THUMB_PATH").orEmpty()
                val appHash = activeIntent.getStringExtra("EXTRA_APP_HASH").orEmpty()
                val rawCategoryExtra = activeIntent.getStringExtra("EXTRA_ARTIFACT_CATEGORY").orEmpty()
                val coroutineScope = rememberCoroutineScope()

                val inferredProjectIdOrSlug = remember(explicitProjectId, gamePath, appHash) {
                    explicitProjectId.ifBlank {
                        val normPath = gamePath.replace('\\', '/')
                        val marker = "/dusk/projects/"
                        if (normPath.contains(marker)) {
                            normPath.substringAfter(marker).substringBefore('/')
                        } else {
                            sandboxVfs.findProjectSlugByIdOrSlug(appHash).orEmpty()
                        }
                    }
                }

                var preflightResult by remember(inferredProjectIdOrSlug) { mutableStateOf<ProjectPreflightResult?>(null) }
                LaunchedEffect(inferredProjectIdOrSlug) {
                    preflightResult = if (inferredProjectIdOrSlug.isNotBlank()) {
                        projectLoader.preflightProject(inferredProjectIdOrSlug)
                    } else null
                }

                val activePreflight = preflightResult?.takeIf { it.ok && it.manifest != null }
                val projectOriginLaunchUrl = activePreflight?.launchUrl
                val loadKey = "$gamePath|$appHash|$gameTitle|${projectOriginLaunchUrl.orEmpty()}|${activePreflight?.manifest?.currentRevision ?: 0}"

                val isRemoteUrl = remember(gamePath) {
                    gamePath.startsWith("http://", ignoreCase = true) ||
                        gamePath.startsWith("https://", ignoreCase = true)
                }
                val rawHtml = remember(loadKey, activePreflight) {
                    val mainFile = activePreflight?.let { pf ->
                        pf.projectRoot?.let { root ->
                            sandboxVfs.resolveSafePath(root, pf.manifest?.normalizedMainPath().orEmpty())
                        }
                    }
                    when {
                        mainFile != null && mainFile.exists() -> runCatching { mainFile.readText(Charsets.UTF_8) }.getOrElse { "" }
                        !isRemoteUrl && gamePath.isNotEmpty() -> {
                            val f = File(gamePath)
                            if (f.exists()) runCatching { f.readText(Charsets.UTF_8) }.getOrElse { "" } else ""
                        }
                        else -> ""
                    }
                }
                val resolvedScope = remember(loadKey, appHash, gameTitle, activePreflight) {
                    (activePreflight?.manifest?.projectId ?: appHash)
                        .replace(Regex("[^A-Za-z0-9_-]"), "")
                        .ifBlank { gameTitle.hashCode().toUInt().toString(16) }
                }
                val preparedHtml = remember(loadKey, rawHtml, resolvedScope) {
                    if (rawHtml.isNotBlank()) {
                        injectWindowRuntimeBridge(
                            html = LegacyHtmlNormalizer.ensurePlayableHtml(rawHtml),
                            scopeName = resolvedScope
                        )
                    } else ""
                }
                val artifactCategory = remember(loadKey, rawCategoryExtra, rawHtml) {
                    runCatching {
                        if (rawCategoryExtra.isNotBlank()) ArtifactCategory.valueOf(rawCategoryExtra) else null
                    }.getOrNull() ?: ArtifactClassifier.classify(
                        title = gameTitle,
                        partialSource = rawHtml
                    ).category
                }
                val isMotionStage = remember(loadKey, artifactCategory, rawHtml, isRemoteUrl) {
                    !isRemoteUrl && (
                        artifactCategory == ArtifactCategory.ANIMATION_MOTION ||
                            LegacyHtmlNormalizer.isMotionStageHtml(rawHtml)
                        )
                }
                val isContextualBarMedium = !isMotionStage && (
                    artifactCategory == ArtifactCategory.WEBSITE ||
                        artifactCategory == ArtifactCategory.DOCUMENT
                    )

                LaunchedEffect(loadKey, preparedHtml, thumbPath, resolvedScope, activePreflight) {
                    currentTitle = gameTitle
                    currentThumbPath = thumbPath
                    currentAppScope = resolvedScope
                    currentRawHtml = rawHtml
                    currentPreparedHtml = preparedHtml
                    currentProjectSlug = activePreflight?.manifest?.slug
                    currentProjectRevision = activePreflight?.manifest?.currentRevision ?: 1
                    currentDeclaredPermissions = activePreflight?.allowedPermissions.orEmpty()
                    val declaredOrient = activePreflight?.manifest?.orientation?.takeIf { it.isNotBlank() && it != "auto" }
                        ?: extractDeclaredOrientation(preparedHtml)
                    declaredOrient?.let { declared -> applyRequestedOrientation(declared) }
                }

                var isExpandedControl by remember { mutableStateOf(false) }
                var showContextualBar by remember(loadKey) { mutableStateOf(isContextualBarMedium) }
                var desktopWidePreview by remember(loadKey) { mutableStateOf(false) }
                var isDesktopUserAgent by remember(loadKey) { mutableStateOf(false) }
                var canGoBackState by remember(loadKey) { mutableStateOf(false) }
                var canGoForwardState by remember(loadKey) { mutableStateOf(false) }
                var isImmersive by remember(loadKey) { mutableStateOf(!isContextualBarMedium) }
                var motionPlaying by remember(loadKey) { mutableStateOf(true) }
                var motionHasMusePlayer by remember(loadKey) { mutableStateOf(false) }
                var motionControlsVisible by remember(loadKey) { mutableStateOf(true) }
                LaunchedEffect(loadKey, isMotionStage) {
                    if (!isMotionStage) return@LaunchedEffect
                    while (true) {
                        delay(700L)
                        activeWebView?.evaluateJavascript(
                            "(function(){try{var p=window.__aioMusePlayer;if(!p)return '0|0';return '1|'+(p.playing?'1':'0');}catch(e){return '0|0';}})()"
                        ) { raw ->
                            val clean = raw?.trim('"').orEmpty()
                            val parts = clean.split('|')
                            if (parts.size == 2) {
                                motionHasMusePlayer = parts[0] == "1"
                                if (parts[0] == "1") {
                                    motionPlaying = parts[1] == "1"
                                }
                            }
                        }
                    }
                }
                LaunchedEffect(isContextualBarMedium, showContextualBar) {
                    val hideBars = !isContextualBarMedium || !showContextualBar
                    isImmersive = hideBars
                    immersiveEnabled = hideBars
                    configureFullscreenWindow(hideSystemBars = hideBars)
                }
                var isLandscapeLocked by remember(loadKey) {
                    mutableStateOf(
                        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
                            extractDeclaredOrientation(preparedHtml) == "landscape"
                    )
                }
                val staticReport = remember(loadKey, rawHtml, isRemoteUrl) {
                    if (!isRemoteUrl && rawHtml.isNotBlank()) {
                        AioStaticValidator.validate(
                            filePath = gamePath.ifBlank { "index.html" },
                            rawContent = rawHtml,
                            requireEmbeddedIndex = false
                        )
                    } else null
                }
                var bypassStaticGate by remember(loadKey) { mutableStateOf(false) }
                var isLoading by remember(loadKey) { mutableStateOf(true) }
                var loadError by remember(loadKey, staticReport) {
                    mutableStateOf<String?>(
                        if (staticReport != null && !staticReport.passed) {
                            staticReport.toSummaryText()
                        } else null
                    )
                }
                var showConsoleDialog by remember { mutableStateOf(false) }
                var showInstallWizard by remember { mutableStateOf(false) }
                var snapshotToast by remember { mutableStateOf<String?>(null) }
                var splashStallWarning by remember(loadKey) { mutableStateOf<String?>(null) }
                var handleOffsetY by remember { mutableFloatStateOf(0f) }
                var handleIdleDimmed by remember { mutableStateOf(false) }
                val runtimeLogs = remember(loadKey) { mutableStateListOf<String>() }
                val runtimeErrors = remember(loadKey) { mutableStateListOf<String>() }
                val runtimeErrorCounts = remember(loadKey) { mutableStateMapOf<String, Int>() }

                fun recordRuntimeError(errMsg: String) {
                    val trimmed = errMsg.trim()
                    if (trimmed.isBlank()) return
                    val prevCount = runtimeErrorCounts[trimmed] ?: 0
                    runtimeErrorCounts[trimmed] = prevCount + 1
                    if (prevCount == 0 && runtimeErrors.size < 40) {
                        runtimeErrors.add(trimmed)
                    }
                    if (runtimeLogs.size < 100 && (prevCount == 0 || prevCount % 5 == 0)) {
                        runtimeLogs.add(if (prevCount > 0) "ERR (×${prevCount + 1}): $trimmed" else "ERR: $trimmed")
                    }
                }

                LaunchedEffect(Unit) {
                    toastSink = { msg -> snapshotToast = msg }
                }

                LaunchedEffect(activeWebView) {
                    MediaPlaybackBus.state.collect { snap ->
                        val wv = activeWebView ?: return@collect
                        val js = "window.__aioOnMediaState && window.__aioOnMediaState(${snap.toJsonString()});"
                        wv.evaluateJavascript(js, null)
                    }
                }

                LaunchedEffect(activeWebView) {
                    AioAuthEventBus.signOutEvents.collect {
                        runCatching {
                            val cm = CookieManager.getInstance()
                            cm.removeAllCookies(null)
                            cm.flush()
                        }
                        runCatching { WebStorage.getInstance().deleteAllData() }
                        activeWebView?.let { wv ->
                            wv.clearCache(true)
                            wv.evaluateJavascript(
                                "window.dispatchEvent(new CustomEvent('aio_signed_out'));",
                                null
                            )
                        }
                    }
                }

                LaunchedEffect(isExpandedControl, handleOffsetY) {
                    if (isExpandedControl) {
                        handleIdleDimmed = false
                    } else {
                        handleIdleDimmed = false
                        delay(2200L)
                        handleIdleDimmed = true
                    }
                }
                var jsAlertText by remember { mutableStateOf<String?>(null) }
                var jsAlertResult by remember { mutableStateOf<JsResult?>(null) }
                var jsConfirmText by remember { mutableStateOf<String?>(null) }
                var jsConfirmResult by remember { mutableStateOf<JsResult?>(null) }
                var jsPromptText by remember { mutableStateOf<String?>(null) }
                var jsPromptDraft by remember { mutableStateOf("") }
                var jsPromptResult by remember { mutableStateOf<JsPromptResult?>(null) }
                var pendingWebPermission by remember { mutableStateOf<PendingWebPermissionPrompt?>(null) }
                var pendingDownloadConfirm by remember { mutableStateOf<PendingDownloadPrompt?>(null) }
                var pendingExternalLink by remember { mutableStateOf<PendingExternalLinkPrompt?>(null) }
                var reloadCounter by remember(loadKey) { mutableStateOf(0) }

                LaunchedEffect(snapshotToast) {
                    if (snapshotToast != null) {
                        delay(1800L)
                        snapshotToast = null
                    }
                }

                // Never hang on the loading spinner if a script stalls onPageCommitVisible/onPageFinished
                LaunchedEffect(loadKey, reloadCounter, isLoading) {
                    if (isLoading) {
                        delay(1800L)
                        isLoading = false
                    }
                }

                // 5-second splash freeze watchdog: inspect window.AIO_APP_READY after 5s
                LaunchedEffect(loadKey, reloadCounter, isRemoteUrl, bypassStaticGate, activePreflight) {
                    if (isRemoteUrl) return@LaunchedEffect
                    splashStallWarning = null
                    delay(5_000L)
                    val wv = activeWebView ?: return@LaunchedEffect
                    wv.evaluateJavascript(
                        """
                        (function(){
                          try {
                            if (window.AIO_APP_READY === true) return 'READY';
                            var bodyText = (document.body && document.body.innerText || '').trim();
                            var hasCanvas = !!document.querySelector('canvas,svg,button,main');
                            if (!hasCanvas && bodyText.length < 12) return 'BLANK';
                            return 'STALLED';
                          } catch(e) { return 'ERR'; }
                        })();
                        """.trimIndent()
                    ) { res ->
                        val clean = res?.trim('"').orEmpty()
                        if (clean == "BLANK" || clean == "STALLED" || clean == "ERR") {
                            splashStallWarning = if (runtimeErrors.isNotEmpty()) {
                                "Startup stalled (${runtimeErrors.size} error${if (runtimeErrors.size == 1) "" else "s"}) · Tap to inspect"
                            } else {
                                "Startup taking longer than 5s · Tap to inspect Console"
                            }
                        } else if (runtimeErrors.isEmpty() && activePreflight?.manifest != null) {
                            coroutineScope.launch {
                                projectLoader.markRevisionHealthy(
                                    activePreflight.manifest.projectId,
                                    activePreflight.manifest.currentRevision
                                )
                            }
                        }
                    }
                }

                fun captureThumbnail(forceToast: Boolean = false) {
                    val wv = activeWebView ?: return
                    if (thumbPath.isBlank() || wv.width < 64 || wv.height < 64) return
                    captureWebViewThumbnail(wv, thumbPath) { saved, bmp ->
                        if (saved && bmp != null) {
                            applyTaskDescription(gameTitle, bmp)
                            if (forceToast) snapshotToast = "Thumbnail saved"
                        } else if (forceToast) {
                            snapshotToast = "Frame not ready yet"
                        }
                    }
                }

                fun applyDesktopUserAgent(useDesktop: Boolean) {
                    val wv = activeWebView ?: return
                    desktopModeFlag = useDesktop
                    isDesktopUserAgent = useDesktop
                    desktopWidePreview = useDesktop
                    wv.settings.userAgentString = if (useDesktop) {
                        DESKTOP_CHROME_UA
                    } else {
                        defaultUserAgent ?: WebSettings.getDefaultUserAgent(this@GameWindowActivity)
                    }
                    wv.settings.useWideViewPort = true
                    wv.settings.loadWithOverviewMode = useDesktop
                    wv.settings.setSupportZoom(useDesktop)
                    wv.settings.builtInZoomControls = useDesktop
                    wv.settings.displayZoomControls = false
                    val dpr = resources.displayMetrics.density.coerceAtLeast(1f)
                    val wvCssW = (wv.width / dpr).coerceAtLeast(320f)
                    val desktopScalePct = if (useDesktop && wv.width > 0) {
                        ((wvCssW / 1120f) * 100f).roundToInt().coerceIn(25, 100)
                    } else 0
                    wv.setInitialScale(desktopScalePct)
                    if (isRemoteUrl) {
                        wv.reload()
                    } else {
                        wv.evaluateJavascript(buildDesktopViewportJs(wv, useDesktop), null)
                        wv.requestLayout()
                        wv.post { pushNativeViewportToWebView(wv) }
                    }
                    snapshotToast = if (useDesktop) "Desktop Chrome mode" else "Mobile view"
                }

                BackHandler {
                    val wv = activeWebView
                    if (customVideoView != null) {
                        customViewCallback?.onCustomViewHidden()
                        customViewCallback = null
                        customVideoView = null
                    } else if (isExpandedControl) {
                        isExpandedControl = false
                    } else if (wv?.canGoBack() == true) {
                        wv.goBack()
                    } else {
                        finish()
                    }
                }

                val rootBackdropColor = if (pageIsLight) Color(0xFFFDFCFA) else Color(0xFF0A0C12)
                val barSurfaceColor = if (pageIsLight) Color(0xFFFDFCFA) else Color(0xFF0F131D)
                val barInkColor = if (pageIsLight) Color(0xFF14151A) else Color(0xFFF3F4F6)
                val barBorderColor = if (pageIsLight) Color(0xFF14151A).copy(alpha = 0.08f) else Color.White.copy(alpha = 0.09f)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(rootBackdropColor)
                        .testTag("standalone_app_window")
                ) {
                    if (isContextualBarMedium && showContextualBar) {
                        Surface(
                            color = barSurfaceColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("contextual_medium_bar")
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    IconButton(
                                        onClick = { finish() },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Close viewer",
                                            tint = barInkColor.copy(alpha = 0.78f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    if (isRemoteUrl || canGoBackState || canGoForwardState) {
                                        IconButton(
                                            onClick = { activeWebView?.goBack() },
                                            enabled = canGoBackState,
                                            modifier = Modifier.size(36.dp).testTag("webview_nav_back_btn")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Outlined.ArrowBack,
                                                contentDescription = "Back",
                                                tint = barInkColor.copy(alpha = if (canGoBackState) 0.85f else 0.28f),
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { activeWebView?.goForward() },
                                            enabled = canGoForwardState,
                                            modifier = Modifier.size(36.dp).testTag("webview_nav_forward_btn")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Outlined.ArrowForward,
                                                contentDescription = "Forward",
                                                tint = barInkColor.copy(alpha = if (canGoForwardState) 0.85f else 0.28f),
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (artifactCategory == ArtifactCategory.WEBSITE) {
                                            if (isRemoteUrl) gamePath.removePrefix("https://").removePrefix("http://") else "${gameTitle.lowercase().replace(' ', '-')}.aio"
                                        } else {
                                            gameTitle
                                        },
                                        fontFamily = if (artifactCategory == ArtifactCategory.WEBSITE) JetBrainsMonoFamily else SpaceGroteskFamily,
                                        fontSize = 12.5.sp,
                                        color = barInkColor.copy(alpha = 0.82f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 4.dp)
                                    )
                                    if (artifactCategory == ArtifactCategory.WEBSITE) {
                                        Surface(
                                            onClick = { applyDesktopUserAgent(!isDesktopUserAgent) },
                                            color = if (isDesktopUserAgent) barInkColor.copy(alpha = 0.10f) else Color.Transparent,
                                            border = BorderStroke(0.9.dp, barBorderColor),
                                            shape = RoundedCornerShape(4.dp),
                                            modifier = Modifier.testTag("website_width_toggle_btn")
                                        ) {
                                            Text(
                                                text = if (isDesktopUserAgent || desktopWidePreview) "Desktop" else "Mobile",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 11.sp,
                                                color = barInkColor.copy(alpha = 0.86f),
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                runtimeErrors.clear()
                                                isLoading = true
                                                if (isRemoteUrl) activeWebView?.reload() else activeWebView?.loadDataWithBaseURL(
                                                    LegacyHtmlNormalizer.LEGACY_ORIGIN_BASE_URL,
                                                    preparedHtml,
                                                    "text/html",
                                                    "utf-8",
                                                    null
                                                )
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Default.Refresh, contentDescription = "Reload", tint = barInkColor.copy(alpha = 0.78f), modifier = Modifier.size(17.dp))
                                        }
                                    } else {
                                        IconButton(
                                            onClick = {
                                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_SUBJECT, "$gameTitle.html")
                                                    putExtra(Intent.EXTRA_TEXT, if (rawHtml.isNotBlank()) rawHtml else gamePath)
                                                }
                                                runCatching { startActivity(Intent.createChooser(sendIntent, "Share $gameTitle")) }
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(Icons.Default.Share, contentDescription = "Share document", tint = barInkColor.copy(alpha = 0.78f), modifier = Modifier.size(17.dp))
                                        }
                                    }
                                    if (!isRemoteUrl && preparedHtml.isNotBlank()) {
                                        IconButton(
                                            onClick = { showInstallWizard = true },
                                            modifier = Modifier.size(36.dp).testTag("app_window_bar_install_btn")
                                        ) {
                                            Icon(
                                                Icons.Outlined.InstallMobile,
                                                contentDescription = "Install app as APK or Home shortcut",
                                                tint = barInkColor.copy(alpha = 0.78f),
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { showContextualBar = false },
                                        modifier = Modifier.size(36.dp).testTag("doc_focus_fullscreen_btn")
                                    ) {
                                        Icon(Icons.Outlined.Fullscreen, contentDescription = "Hide top bar", tint = barInkColor.copy(alpha = 0.76f), modifier = Modifier.size(17.dp))
                                    }
                                }
                                androidx.compose.material3.HorizontalDivider(
                                    thickness = 0.75.dp,
                                    color = barBorderColor
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        if (isRemoteUrl || preparedHtml.isNotBlank()) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    setBackgroundColor(
                                        if (pageIsLight) android.graphics.Color.parseColor("#F6F7FA")
                                        else android.graphics.Color.parseColor("#05070E")
                                    )
                                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
                                    }
                                    isFocusable = true
                                    isFocusableInTouchMode = true
                                    overScrollMode = View.OVER_SCROLL_NEVER

                                    if (defaultUserAgent == null) {
                                        defaultUserAgent = settings.userAgentString
                                    }
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.javaScriptCanOpenWindowsAutomatically = false
                                    settings.setSupportMultipleWindows(false)
                                    // Keep true 1:1 device-width CSS pixels instead of Chromium's 980px desktop overview zoom-out
                                    settings.loadWithOverviewMode = false
                                    settings.useWideViewPort = true
                                    settings.textZoom = 100
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                        settings.offscreenPreRaster = true
                                    }
                                    settings.setSupportZoom(false)
                                    settings.builtInZoomControls = false
                                    settings.displayZoomControls = false
                                    settings.mediaPlaybackRequiresUserGesture = isRemoteUrl
                                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    @Suppress("DEPRECATION")
                                    settings.allowFileAccessFromFileURLs = false
                                    @Suppress("DEPRECATION")
                                    settings.allowUniversalAccessFromFileURLs = false
                                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        settings.safeBrowsingEnabled = true
                                    }
                                    @Suppress("DEPRECATION")
                                    settings.databaseEnabled = true

                                    setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                                        val cleanName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                                            .ifBlank { "aio_download" }
                                        when {
                                            url.startsWith("data:", ignoreCase = true) -> {
                                                pendingDownloadDataUrl = url
                                                runCatching { createDownloadDocumentLauncher.launch(cleanName) }
                                                    .onFailure {
                                                        pendingDownloadDataUrl = null
                                                        snapshotToast = "Unable to export file"
                                                    }
                                            }
                                            url.startsWith("blob:", ignoreCase = true) -> {
                                                val safeJsUrl = JSONObject.quote(url)
                                                val safeJsName = JSONObject.quote(cleanName)
                                                evaluateJavascript(
                                                    """
                                                    (function(){
                                                      fetch($safeJsUrl).then(function(r){return r.blob();}).then(function(b){
                                                        var fr = new FileReader();
                                                        fr.onloadend = function(){
                                                          if (window.AIOBridge && window.AIOBridge.callNative) {
                                                            window.AIOBridge.callNative('receiveBlobDownload', { filename: $safeJsName, dataUrl: String(fr.result || '') });
                                                          }
                                                        };
                                                        fr.readAsDataURL(b);
                                                      }).catch(function(){});
                                                    })();
                                                    """.trimIndent(),
                                                    null
                                                )
                                            }
                                            url.startsWith("http://", ignoreCase = true) ||
                                                url.startsWith("https://", ignoreCase = true) -> {
                                                val dlHost = runCatching { Uri.parse(url).host.orEmpty() }.getOrDefault("")
                                                pendingDownloadConfirm = PendingDownloadPrompt(
                                                    url = url,
                                                    fileName = cleanName,
                                                    host = dlHost.ifBlank { "remote host" },
                                                    mimeType = mimetype,
                                                    userAgent = userAgent
                                                )
                                            }
                                        }
                                    }

                                    // Sync real native CSS viewport whenever immersive system bars toggle or device rotates
                                    addOnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                                        val newW = right - left
                                        val newH = bottom - top
                                        val oldW = oldRight - oldLeft
                                        val oldH = oldBottom - oldTop
                                        if (newW > 0 && newH > 0 && (newW != oldW || newH != oldH)) {
                                            pushNativeViewportToWebView(v as? WebView)
                                        }
                                    }

                                    if (!isRemoteUrl && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                                        WebViewCompat.addWebMessageListener(
                                            this,
                                            "__aioNativeBridgePort",
                                            WebViewBridgeSecurity.ALLOWED_ORIGIN_RULES
                                        ) { _, message, sourceOrigin, _, replyProxy ->
                                            handleWebBridgeMessage(
                                                rawMessage = message.data,
                                                sourceOrigin = sourceOrigin,
                                                replyProxy = replyProxy
                                            ) { msg ->
                                                runOnUiThread {
                                                    val lower = msg.lowercase()
                                                    val benign = lower.contains("resizeobserver loop") ||
                                                        lower.contains("favicon") ||
                                                        lower.contains("audiocontext was not allowed to start") ||
                                                        lower.contains("play() request was interrupted")
                                                    if (!benign) {
                                                        recordRuntimeError(msg)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    webChromeClient = object : WebChromeClient() {
                                        override fun onShowFileChooser(
                                            webView: WebView?,
                                            callback: ValueCallback<Array<Uri>>?,
                                            fileChooserParams: FileChooserParams?
                                        ): Boolean {
                                            filePathCallback?.onReceiveValue(null)
                                            filePathCallback = callback
                                            val chooserIntent = runCatching {
                                                fileChooserParams?.createIntent()
                                            }.getOrNull() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                                addCategory(Intent.CATEGORY_OPENABLE)
                                                type = "*/*"
                                            }
                                            return runCatching {
                                                fileChooserLauncher.launch(chooserIntent)
                                                true
                                            }.getOrElse {
                                                filePathCallback?.onReceiveValue(null)
                                                filePathCallback = null
                                                false
                                            }
                                        }

                                        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                            if (view == null) return
                                            if (customVideoView != null) {
                                                callback?.onCustomViewHidden()
                                                return
                                            }
                                            customVideoView = view
                                            customViewCallback = callback
                                        }

                                        override fun onHideCustomView() {
                                            customVideoView = null
                                            customViewCallback?.onCustomViewHidden()
                                            customViewCallback = null
                                        }

                                        override fun onPermissionRequest(request: PermissionRequest?) {
                                            if (request == null) return
                                            val reqOrigin = request.origin
                                            val originHost = reqOrigin?.host?.lowercase().orEmpty()
                                            val originScheme = reqOrigin?.scheme?.lowercase().orEmpty()
                                            val activeSlug = currentProjectSlug?.trim()?.takeIf { it.isNotBlank() }
                                            val originAllowed = if (isRemoteUrl) {
                                                val loadedHost = runCatching { Uri.parse(gamePath).host?.lowercase().orEmpty() }.getOrDefault("")
                                                originScheme == "https" && loadedHost.isNotBlank() && originHost == loadedHost
                                            } else if (activeSlug != null) {
                                                originScheme == "https" && originHost == "p-$activeSlug.aio.local"
                                            } else {
                                                WebViewBridgeSecurity.isAllowedBridgeOrigin(reqOrigin)
                                            }
                                            if (!originAllowed) {
                                                runOnUiThread { request.deny() }
                                                return
                                            }

                                            val declared = currentDeclaredPermissions
                                            val eligibleResources = mutableListOf<String>()
                                            request.resources?.forEach { res ->
                                                when (res) {
                                                    PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                                                        val declaredMic = activeSlug == null ||
                                                            declared.any { it in setOf("mic", "microphone", "record_audio", "audio") }
                                                        if (declaredMic && ContextCompat.checkSelfPermission(
                                                                this@GameWindowActivity,
                                                                android.Manifest.permission.RECORD_AUDIO
                                                            ) == PackageManager.PERMISSION_GRANTED
                                                        ) {
                                                            eligibleResources.add(res)
                                                        }
                                                    }
                                                    PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                                                        val declaredCam = activeSlug == null ||
                                                            declared.any { it in setOf("camera", "video") }
                                                        if (declaredCam && ContextCompat.checkSelfPermission(
                                                                this@GameWindowActivity,
                                                                android.Manifest.permission.CAMERA
                                                            ) == PackageManager.PERMISSION_GRANTED
                                                        ) {
                                                            eligibleResources.add(res)
                                                        }
                                                    }
                                                }
                                            }
                                            runOnUiThread {
                                                if (eligibleResources.isNotEmpty()) {
                                                    pendingWebPermission?.request?.deny()
                                                    pendingWebPermission = PendingWebPermissionPrompt(
                                                        request = request,
                                                        resources = eligibleResources,
                                                        originLabel = reqOrigin?.toString().orEmpty().ifBlank { "App sandbox" }
                                                    )
                                                } else {
                                                    request.deny()
                                                }
                                            }
                                        }

                                        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                            val cm = consoleMessage ?: return super.onConsoleMessage(consoleMessage)
                                            val rawText = cm.message().orEmpty()
                                            val rawLine = cm.lineNumber()
                                            val userLine = if (currentRawHtml.isNotBlank() && currentPreparedHtml.isNotBlank()) {
                                                LegacyHtmlNormalizer.mapRuntimeLineToUserLine(currentRawHtml, currentPreparedHtml, rawLine)
                                            } else rawLine
                                            val entry = "[${cm.messageLevel()}] $rawText (L$userLine)"
                                            runOnUiThread {
                                                if (runtimeLogs.size < 80) runtimeLogs.add(entry)
                                                if (cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                                    val lower = rawText.lowercase()
                                                    val benign = lower.contains("resizeobserver loop") ||
                                                        lower.contains("favicon") ||
                                                        lower.contains("audiocontext was not allowed to start") ||
                                                        lower.contains("play() request was interrupted")
                                                    if (!benign) {
                                                        val shortMsg = "$rawText (L$userLine)"
                                                        recordRuntimeError(shortMsg)
                                                    }
                                                }
                                            }
                                            return true
                                        }

                                        override fun onJsAlert(
                                            view: WebView?,
                                            url: String?,
                                            message: String?,
                                            result: JsResult?
                                        ): Boolean {
                                            jsAlertText = message ?: ""
                                            jsAlertResult = result
                                            return true
                                        }

                                        override fun onJsConfirm(
                                            view: WebView?,
                                            url: String?,
                                            message: String?,
                                            result: JsResult?
                                        ): Boolean {
                                            jsConfirmText = message ?: ""
                                            jsConfirmResult = result
                                            return true
                                        }

                                        override fun onJsPrompt(
                                            view: WebView?,
                                            url: String?,
                                            message: String?,
                                            defaultValue: String?,
                                            result: JsPromptResult?
                                        ): Boolean {
                                            jsPromptText = message ?: ""
                                            jsPromptDraft = defaultValue ?: ""
                                            jsPromptResult = result
                                            return true
                                        }
                                    }

                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val targetUri = request?.url ?: return false
                                            val scheme = targetUri.scheme?.lowercase().orEmpty()
                                            if (scheme == "file" || scheme == "content") {
                                                return true
                                            }
                                            if (isRemoteUrl) {
                                                return if (scheme == "http" || scheme == "https" || scheme == "about") {
                                                    false
                                                } else {
                                                    if (scheme in ALLOWED_EXTERNAL_SCHEMES) {
                                                        pendingExternalLink = PendingExternalLinkPrompt(targetUri, scheme)
                                                    }
                                                    true
                                                }
                                            }
                                            if (request.isForMainFrame) {
                                                val urlStr = targetUri.toString()
                                                val activeSlug = currentProjectSlug?.trim()?.takeIf { it.isNotBlank() }
                                                val targetHostSlug = ProjectWebViewLoader.resolveHostSlug(targetUri)
                                                val isSameProjectOrigin = if (activeSlug != null) {
                                                    targetHostSlug != null && targetHostSlug.equals(activeSlug, ignoreCase = true)
                                                } else {
                                                    urlStr.startsWith(LegacyHtmlNormalizer.LEGACY_ORIGIN_BASE_URL) ||
                                                        WebViewBridgeSecurity.isAllowedBridgeOrigin(targetUri)
                                                }
                                                val isLocalSandbox = isSameProjectOrigin ||
                                                    scheme == "about" || scheme == "data" || scheme == "blob"
                                                if (!isLocalSandbox) {
                                                    if (scheme in ALLOWED_EXTERNAL_SCHEMES) {
                                                        pendingExternalLink = PendingExternalLinkPrompt(targetUri, scheme)
                                                    }
                                                    return true
                                                }
                                            }
                                            return false
                                        }

                                        override fun shouldInterceptRequest(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): WebResourceResponse? {
                                            val reqUri = request?.url
                                            val hostSlug = ProjectWebViewLoader.resolveHostSlug(reqUri)
                                            if (hostSlug != null || currentProjectSlug != null) {
                                                val served = projectLoader.interceptRequest(
                                                    request = request,
                                                    expectedProjectSlug = currentProjectSlug,
                                                    expectedRevision = currentProjectRevision,
                                                    mainEntryHtmlTransform = { rawEntry ->
                                                        injectWindowRuntimeBridge(
                                                            html = LegacyHtmlNormalizer.ensurePlayableHtml(rawEntry),
                                                            scopeName = currentAppScope
                                                        )
                                                    },
                                                    onDiagnosticError = { diag ->
                                                        runOnUiThread { recordRuntimeError(diag) }
                                                    }
                                                )
                                                if (served != null) return served
                                            }
                                            val scopedCorsHeaders = ProjectWebViewLoader.corsHeadersForSlug(currentProjectSlug)
                                            if (request?.method.equals("OPTIONS", ignoreCase = true)) {
                                                return WebResourceResponse(
                                                    "text/plain",
                                                    "UTF-8",
                                                    204,
                                                    "No Content",
                                                    scopedCorsHeaders,
                                                    ByteArrayInputStream(ByteArray(0))
                                                )
                                            }
                                            val path = reqUri?.path?.lowercase().orEmpty()
                                            if (path.endsWith("/favicon.ico") || path.endsWith("/favicon.png")) {
                                                return WebResourceResponse(
                                                    "image/x-icon",
                                                    "UTF-8",
                                                    200,
                                                    "OK",
                                                    scopedCorsHeaders,
                                                    ByteArrayInputStream(ByteArray(0))
                                                )
                                            }
                                            val bundledPath = reqUri?.let(::resolveBundledVendorAssetPath)
                                            if (bundledPath != null) {
                                                val vendorCors = ProjectWebViewLoader.corsHeadersForVendorAsset()
                                                if (request.method.equals("OPTIONS", ignoreCase = true)) {
                                                    return WebResourceResponse(
                                                        "text/plain",
                                                        "UTF-8",
                                                        204,
                                                        "No Content",
                                                        vendorCors,
                                                        ByteArrayInputStream(ByteArray(0))
                                                    )
                                                }
                                                val mime = ProjectWebViewLoader.mimeTypeForPath(bundledPath)
                                                val stream = runCatching { assets.open(bundledPath) }.getOrNull()
                                                if (stream != null) {
                                                    return WebResourceResponse(
                                                        mime,
                                                        "UTF-8",
                                                        200,
                                                        "OK",
                                                        vendorCors,
                                                        stream
                                                    )
                                                }
                                            }
                                            projectLoader.tryServeAioMedia(request)?.let { return it }
                                            return super.shouldInterceptRequest(view, request)
                                        }

                                        override fun doUpdateVisitedHistory(
                                            view: WebView?,
                                            url: String?,
                                            isReload: Boolean
                                        ) {
                                            super.doUpdateVisitedHistory(view, url, isReload)
                                            canGoBackState = view?.canGoBack() == true
                                            canGoForwardState = view?.canGoForward() == true
                                        }

                                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                            super.onPageStarted(view, url, favicon)
                                            canGoBackState = view?.canGoBack() == true
                                            canGoForwardState = view?.canGoForward() == true
                                        }

                                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                                            super.onPageCommitVisible(view, url)
                                            isLoading = false
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            isLoading = false
                                            canGoBackState = view?.canGoBack() == true
                                            canGoForwardState = view?.canGoForward() == true
                                            // Inject real native WebView bounds + fit Desktop width if active
                                            if (desktopModeFlag && view != null) {
                                                view.evaluateJavascript(buildDesktopViewportJs(view, true), null)
                                            }
                                            pushNativeViewportToWebView(view)
                                            view?.postDelayed({ pushNativeViewportToWebView(view) }, 160L)
                                            // Sample page background brightness so contextual bar and backdrop blend seamlessly
                                            view?.evaluateJavascript(
                                                """
                                                (function(){
                                                  try {
                                                    var cands = [
                                                      document.body,
                                                      document.documentElement,
                                                      document.querySelector('#app'),
                                                      document.querySelector('main'),
                                                      document.body && document.body.firstElementChild
                                                    ];
                                                    for (var i = 0; i < cands.length; i++) {
                                                      var el = cands[i];
                                                      if (!el) continue;
                                                      var bg = getComputedStyle(el).backgroundColor || '';
                                                      var m = bg.match(/[\d.]+/g);
                                                      if (!m || m.length < 3) continue;
                                                      var a = m.length >= 4 ? parseFloat(m[3]) : 1;
                                                      if (a < 0.08) continue;
                                                      var lum = (0.299 * parseFloat(m[0]) + 0.587 * parseFloat(m[1]) + 0.114 * parseFloat(m[2])) / 255;
                                                      return lum > 0.54 ? '1' : '0';
                                                    }
                                                    return (window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches) ? '1' : '0';
                                                  } catch(_) { return '0'; }
                                                })();
                                                """.trimIndent()
                                            ) { res ->
                                                val light = res?.contains("1") == true
                                                pageIsLight = light
                                                view.setBackgroundColor(
                                                    if (light) android.graphics.Color.parseColor("#FDFCFA")
                                                    else android.graphics.Color.parseColor("#0A0C12")
                                                )
                                            }
                                            // Auto-capture a real live thumbnail once first frames paint
                                            if (thumbPath.isNotBlank()) {
                                                val target = view ?: return
                                                target.postDelayed({
                                                    if (!isFinishing && !isDestroyed) {
                                                        captureWebViewThumbnail(target, thumbPath) { saved, bmp ->
                                                            if (saved && bmp != null) {
                                                                applyTaskDescription(currentTitle, bmp)
                                                            } else {
                                                                // Retry once after animated title/WebGL finishes warming up
                                                                target.postDelayed({
                                                                    if (!isFinishing && !isDestroyed) {
                                                                        captureWebViewThumbnail(target, thumbPath) { ok2, bmp2 ->
                                                                            if (ok2 && bmp2 != null) {
                                                                                applyTaskDescription(currentTitle, bmp2)
                                                                            }
                                                                        }
                                                                    }
                                                                }, 1900L)
                                                            }
                                                        }
                                                    }
                                                }, 1250L)
                                            }
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?
                                        ) {
                                            if (request?.isForMainFrame == true) {
                                                isLoading = false
                                                loadError = error?.description?.toString() ?: "Failed to render app."
                                            }
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?
                                        ): Boolean {
                                            isLoading = false
                                            loadError = "Renderer crashed. Tap reload to restart $currentTitle."
                                            return true
                                        }
                                    }

                                    loadWhenSized(this, isRemoteUrl, gamePath, preparedHtml, loadKey, projectOriginLaunchUrl)
                                    activeWebView = this
                                }
                            },
                            update = { wv ->
                                if (lastLoadedKey != loadKey) {
                                    loadWhenSized(wv, isRemoteUrl, gamePath, preparedHtml, loadKey, projectOriginLaunchUrl)
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Text(
                                    text = "App bundle not found",
                                    fontFamily = SpaceGroteskFamily,
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Return to chat and open the card again to regenerate its package.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.65f)
                                )
                                TextButton(onClick = { finish() }) { Text("Close") }
                            }
                        }
                    }

                    // Smooth minimal loading scrim
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isLoading,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF05070E).copy(alpha = 0.88f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(30.dp)
                                )
                                Text(
                                    text = gameTitle,
                                    fontFamily = SpaceGroteskFamily,
                                    fontSize = 14.sp,
                                    color = Color.White.copy(alpha = 0.82f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Fatal main-frame or pre-render static gate error recovery card
                    if (loadError != null && !bypassStaticGate) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xEE05070E)),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                color = Color(0xFF0E1422),
                                border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier
                                    .padding(24.dp)
                                    .fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "Could not render $gameTitle",
                                        fontFamily = SpaceGroteskFamily,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp
                                    )
                                    Text(
                                        text = loadError.orEmpty(),
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = Color(0xFFFCA5A5)
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FilledTonalButton(
                                            onClick = {
                                                val errList = buildList {
                                                    loadError?.let { add(it) }
                                                    addAll(runtimeErrors)
                                                }
                                                sendFixToChatAndClose(
                                                    gameTitle = gameTitle,
                                                    errors = errList,
                                                    sourceFile = gamePath.substringAfterLast('/').ifBlank { "index.html" },
                                                    rawSource = rawHtml,
                                                    logs = runtimeLogs.toList()
                                                )
                                            },
                                            modifier = Modifier.testTag("app_load_error_fix_btn")
                                        ) {
                                            Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Fix in Chat")
                                        }
                                        if (staticReport != null && !staticReport.passed) {
                                            TextButton(
                                                onClick = {
                                                    bypassStaticGate = true
                                                    loadError = null
                                                },
                                                modifier = Modifier.testTag("app_load_anyway_btn")
                                            ) {
                                                Text("Load Anyway")
                                            }
                                        } else {
                                            if (activePreflight?.lastWorkingRevision != null) {
                                                TextButton(
                                                    onClick = {
                                                        val pid = activePreflight.manifest?.projectId ?: return@TextButton
                                                        coroutineScope.launch {
                                                            val res = projectLoader.restoreLastWorkingRevision(pid)
                                                            snapshotToast = res.getOrElse { it.message ?: "Restore failed" }
                                                            preflightResult = projectLoader.preflightProject(pid)
                                                            loadError = null
                                                            runtimeErrors.clear()
                                                            reloadCounter++
                                                        }
                                                    },
                                                    modifier = Modifier.testTag("app_restore_last_working_btn")
                                                ) {
                                                    Text("Restore r${activePreflight.lastWorkingRevision}")
                                                }
                                            }
                                            TextButton(onClick = {
                                                loadError = null
                                                runtimeErrors.clear()
                                                runtimeErrorCounts.clear()
                                                isLoading = true
                                                reloadCounter++
                                                activeWebView?.let { wv ->
                                                    loadWhenSized(wv, isRemoteUrl, gamePath, preparedHtml, loadKey, projectOriginLaunchUrl)
                                                }
                                            }) {
                                                Text("Reload")
                                            }
                                        }
                                        TextButton(onClick = { finish() }) {
                                            Text("Close", color = Color.White.copy(alpha = 0.7f))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Non-blocking runtime JS error or 5s splash-stall pill (bottom center)
                    if ((runtimeErrors.isNotEmpty() || splashStallWarning != null) && (loadError == null || bypassStaticGate)) {
                        Surface(
                            color = Color(0xD91A0D12),
                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.50f)),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 12.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { showConsoleDialog = true }
                                .testTag("app_runtime_error_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.BugReport,
                                    contentDescription = "Inspect console errors",
                                    tint = Color(0xFFF87171),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (runtimeErrors.isNotEmpty()) {
                                        val totalHits = runtimeErrorCounts.values.sum().coerceAtLeast(runtimeErrors.size)
                                        "${runtimeErrors.size} issue${if (runtimeErrors.size == 1) "" else "s"} ($totalHits hit${if (totalHits == 1) "" else "s"}) · Console"
                                    } else {
                                        splashStallWarning.orEmpty()
                                    },
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.5.sp,
                                    color = Color(0xFFFCA5A5)
                                )
                            }
                        }
                    }

                    // Snapshot confirmation toast
                    androidx.compose.animation.AnimatedVisibility(
                        visible = snapshotToast != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 14.dp)
                    ) {
                        Surface(
                            color = Color(0xD90B1220),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = snapshotToast.orEmpty(),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // Tap outside the expanded toolbar to collapse cleanly
                    if (isExpandedControl) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { isExpandedControl = false }
                        )
                    }

                    // Dedicated Motion / Animation Stage Viewer chrome (clean cinema player, zero app/game clutter)
                    if (isMotionStage && (loadError == null || bypassStaticGate)) {
                        // Subtle top floating bar (Close + Title + MOTION chip + Console/Toggle)
                        androidx.compose.animation.AnimatedVisibility(
                            visible = motionControlsVisible,
                            enter = fadeIn(tween(180)),
                            exit = fadeOut(tween(160)),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = Color(0xCC0B0F1A),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(end = 12.dp)
                                    ) {
                                        IconButton(
                                            onClick = { finish() },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("motion_stage_close_btn")
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Close animation",
                                                tint = Color.White.copy(alpha = 0.92f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Text(
                                            text = gameTitle,
                                            fontFamily = SpaceGroteskFamily,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Color.White.copy(alpha = 0.94f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(2.dp),
                                            color = Color.White.copy(alpha = 0.12f)
                                        ) {
                                            Text(
                                                text = "MOTION",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White.copy(alpha = 0.78f),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (runtimeErrors.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = Color(0xCC2A0D12),
                                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f))
                                        ) {
                                            IconButton(
                                                onClick = { showConsoleDialog = true },
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .testTag("motion_stage_console_btn")
                                            ) {
                                                Icon(
                                                    Icons.Outlined.BugReport,
                                                    contentDescription = "Inspect animation errors",
                                                    tint = Color(0xFFFCA5A5),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = Color(0xCC0B0F1A),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                                    ) {
                                        IconButton(
                                            onClick = { motionControlsVisible = false },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("motion_stage_hide_ui_btn")
                                        ) {
                                            Icon(
                                                Icons.Outlined.Fullscreen,
                                                contentDescription = "Hide player controls",
                                                tint = Color.White.copy(alpha = 0.88f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Compact reveal chip when controls are hidden
                        if (!motionControlsVisible) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0x990B0F1A),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .navigationBarsPadding()
                                    .padding(14.dp)
                                    .testTag("motion_stage_show_ui_btn")
                            ) {
                                IconButton(
                                    onClick = { motionControlsVisible = true },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.FullscreenExit,
                                        contentDescription = "Show player controls",
                                        tint = Color.White.copy(alpha = 0.9f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        // Floating transport pill at bottom center
                        androidx.compose.animation.AnimatedVisibility(
                            visible = motionControlsVisible,
                            enter = fadeIn(tween(180)),
                            exit = fadeOut(tween(160)),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = if (runtimeErrors.isNotEmpty() || splashStallWarning != null) 58.dp else 16.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0xD90B0F1A),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                shadowElevation = 10.dp,
                                modifier = Modifier.testTag("motion_stage_transport_bar")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            val targetPlay = !motionPlaying
                                            motionPlaying = targetPlay
                                            val js = if (targetPlay) {
                                                "(function(){try{var p=window.__aioMusePlayer;if(p){p.play();return;}var a=document.getAnimations?document.getAnimations():[];a.forEach(function(x){try{x.play();}catch(_){}});window.dispatchEvent(new CustomEvent('aio:motion-play'));}catch(e){}})();"
                                            } else {
                                                "(function(){try{var p=window.__aioMusePlayer;if(p){p.pause();return;}var a=document.getAnimations?document.getAnimations():[];a.forEach(function(x){try{x.pause();}catch(_){}});window.dispatchEvent(new CustomEvent('aio:motion-pause'));}catch(e){}})();"
                                            }
                                            activeWebView?.evaluateJavascript(js, null)
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("motion_stage_play_pause_btn")
                                    ) {
                                        Icon(
                                            imageVector = if (motionPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                            contentDescription = if (motionPlaying) "Pause animation" else "Play animation",
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            motionPlaying = true
                                            activeWebView?.evaluateJavascript(
                                                "(function(){try{var p=window.__aioMusePlayer;if(p){p.seek(0);p.play();return;}var a=document.getAnimations?document.getAnimations():[];a.forEach(function(x){try{x.currentTime=0;x.play();}catch(_){}});window.dispatchEvent(new CustomEvent('aio:motion-restart'));}catch(e){}})();",
                                                null
                                            )
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("motion_stage_restart_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Replay,
                                            contentDescription = "Restart animation",
                                            tint = Color.White.copy(alpha = 0.9f),
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    if (motionHasMusePlayer) {
                                        IconButton(
                                            onClick = {
                                                activeWebView?.evaluateJavascript(
                                                    "(function(){try{var p=window.__aioMusePlayer;if(p&&p.next)p.next();}catch(e){}})();",
                                                    null
                                                )
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("motion_stage_next_scene_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.SkipNext,
                                                contentDescription = "Next scene",
                                                tint = Color.White.copy(alpha = 0.9f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                activeWebView?.evaluateJavascript(
                                                    "(function(){try{var p=window.__aioMusePlayer;return p&&p.svg?p.svg():'';}catch(e){return '';}})()"
                                                ) { rawJsonStr ->
                                                    val svgText = runCatching {
                                                        org.json.JSONTokener(rawJsonStr ?: "\"\"").nextValue()?.toString().orEmpty()
                                                    }.getOrDefault("")
                                                    if (svgText.contains("<svg", ignoreCase = true)) {
                                                        val safeName = gameTitle.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "motion_frame" }
                                                        val exportDir = File(cacheDir, "exports").apply { mkdirs() }
                                                        val outFile = File(exportDir, "$safeName.svg")
                                                        runCatching {
                                                            outFile.writeText(svgText, Charsets.UTF_8)
                                                            val uri = androidx.core.content.FileProvider.getUriForFile(
                                                                this@GameWindowActivity,
                                                                "${packageName}.fileprovider",
                                                                outFile
                                                            )
                                                            val share = Intent(Intent.ACTION_SEND).apply {
                                                                type = "image/svg+xml"
                                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                            }
                                                            startActivity(Intent.createChooser(share, "Export SVG frame"))
                                                        }.onFailure {
                                                            snapshotToast = "Unable to export SVG"
                                                        }
                                                    } else {
                                                        snapshotToast = "SVG frame unavailable"
                                                    }
                                                }
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("motion_stage_export_svg_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Download,
                                                contentDescription = "Export current SVG frame",
                                                tint = Color.White.copy(alpha = 0.9f),
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            val nextLandscape = !isLandscapeLocked
                                            isLandscapeLocked = nextLandscape
                                            applyRequestedOrientation(if (nextLandscape) "landscape" else "portrait")
                                            snapshotToast = if (nextLandscape) "Landscape" else "Portrait"
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("motion_stage_rotate_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ScreenRotation,
                                            contentDescription = "Rotate stage",
                                            tint = Color.White.copy(alpha = 0.9f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            runtimeErrors.clear()
                                            loadError = null
                                            isLoading = true
                                            motionPlaying = true
                                            reloadCounter++
                                            activeWebView?.loadDataWithBaseURL(
                                                LegacyHtmlNormalizer.LEGACY_ORIGIN_BASE_URL,
                                                preparedHtml,
                                                "text/html",
                                                "utf-8",
                                                null
                                            )
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("motion_stage_reload_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "Reload animation",
                                            tint = Color.White.copy(alpha = 0.9f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Slim edge-docked grab handle flush against the right edge at CenterEnd (hidden on Motion Stage)
                    if (!isMotionStage) {
                    val handleAlpha by animateFloatAsState(
                        targetValue = when {
                            isExpandedControl -> 1f
                            runtimeErrors.isNotEmpty() -> 0.85f
                            handleIdleDimmed -> 0.28f
                            else -> 0.68f
                        },
                        animationSpec = tween(durationMillis = 320),
                        label = "aio_edge_handle_alpha"
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .offset { IntOffset(0, handleOffsetY.roundToInt().coerceIn(-380, 380)) }
                            .pointerInput(Unit) {
                                detectVerticalDragGestures { change, dragAmount ->
                                    change.consume()
                                    handleOffsetY = (handleOffsetY + dragAmount).coerceIn(-380f, 380f)
                                }
                            }
                    ) {
                        AnimatedVisibility(
                            visible = isExpandedControl,
                            enter = fadeIn(tween(160)) + slideInHorizontally(tween(180)) { it / 2 },
                            exit = fadeOut(tween(140)) + slideOutHorizontally(tween(160)) { it / 2 }
                        ) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = Color(0xE6090D18),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                shadowElevation = 10.dp,
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    if (canGoBackState) {
                                        IconButton(
                                            onClick = {
                                                activeWebView?.goBack()
                                                isExpandedControl = false
                                            },
                                            modifier = Modifier
                                                .size(42.dp)
                                                .testTag("app_window_back_btn")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Outlined.ArrowBack,
                                                contentDescription = "Navigate back",
                                                tint = Color.White.copy(alpha = 0.92f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            applyDesktopUserAgent(!isDesktopUserAgent)
                                            isExpandedControl = false
                                        },
                                        modifier = Modifier
                                            .size(42.dp)
                                            .testTag("app_window_ua_toggle_btn")
                                    ) {
                                        Icon(
                                            if (isDesktopUserAgent) Icons.Outlined.PhoneAndroid else Icons.Outlined.DesktopWindows,
                                            contentDescription = if (isDesktopUserAgent) "Switch to Mobile View" else "Switch to Desktop Chrome UA",
                                            tint = if (isDesktopUserAgent) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.92f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val nextLandscape = !isLandscapeLocked
                                            isLandscapeLocked = nextLandscape
                                            applyRequestedOrientation(if (nextLandscape) "landscape" else "portrait")
                                            snapshotToast = if (nextLandscape) "Landscape" else "Portrait"
                                            isExpandedControl = false
                                        },
                                        modifier = Modifier
                                            .size(42.dp)
                                            .testTag("app_window_rotate_btn")
                                    ) {
                                        Icon(
                                            Icons.Outlined.ScreenRotation,
                                            contentDescription = "Rotate screen",
                                            tint = Color.White.copy(alpha = 0.92f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            runtimeErrors.clear()
                                            runtimeLogs.clear()
                                            loadError = null
                                            isLoading = true
                                            reloadCounter++
                                            when {
                                                isRemoteUrl -> activeWebView?.reload()
                                                !projectOriginLaunchUrl.isNullOrBlank() -> activeWebView?.loadUrl(projectOriginLaunchUrl)
                                                else -> activeWebView?.loadDataWithBaseURL(
                                                    LegacyHtmlNormalizer.LEGACY_ORIGIN_BASE_URL,
                                                    preparedHtml,
                                                    "text/html",
                                                    "utf-8",
                                                    null
                                                )
                                            }
                                            isExpandedControl = false
                                        },
                                        modifier = Modifier.size(42.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = "Reload app",
                                            tint = Color.White.copy(alpha = 0.92f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    if (thumbPath.isNotBlank()) {
                                        IconButton(
                                            onClick = {
                                                isExpandedControl = false
                                                activeWebView?.postDelayed({ captureThumbnail(forceToast = true) }, 160L)
                                            },
                                            modifier = Modifier.size(42.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.CameraAlt,
                                                contentDescription = "Update card thumbnail",
                                                tint = Color.White.copy(alpha = 0.92f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            if (isContextualBarMedium) {
                                                showContextualBar = !showContextualBar
                                            } else {
                                                isImmersive = !isImmersive
                                                immersiveEnabled = isImmersive
                                                configureFullscreenWindow(hideSystemBars = isImmersive)
                                                activeWebView?.postDelayed({ pushNativeViewportToWebView(activeWebView) }, 140L)
                                            }
                                            isExpandedControl = false
                                        },
                                        modifier = Modifier.size(42.dp)
                                    ) {
                                        Icon(
                                            if (isImmersive) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                                            contentDescription = if (isImmersive) "Show chrome & bars" else "Immersive fullscreen",
                                            tint = Color.White.copy(alpha = 0.92f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            isExpandedControl = false
                                            showConsoleDialog = true
                                        },
                                        modifier = Modifier.size(42.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.BugReport,
                                            contentDescription = "Console logs",
                                            tint = if (runtimeErrors.isNotEmpty()) Color(0xFFF87171) else Color.White.copy(alpha = 0.88f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    if (!isRemoteUrl && rawHtml.isNotBlank()) {
                                        IconButton(
                                            onClick = {
                                                isExpandedControl = false
                                                showInstallWizard = true
                                            },
                                            modifier = Modifier
                                                .size(42.dp)
                                                .testTag("app_window_pin_btn")
                                        ) {
                                            Icon(
                                                Icons.Outlined.InstallMobile,
                                                contentDescription = "Install app as APK or shortcut",
                                                tint = Color.White.copy(alpha = 0.92f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    if (runtimeErrors.isNotEmpty() && !isRemoteUrl) {
                                        IconButton(
                                            onClick = {
                                                isExpandedControl = false
                                                sendFixToChatAndClose(
                                                    gameTitle = gameTitle,
                                                    errors = runtimeErrors.toList(),
                                                    sourceFile = gamePath.substringAfterLast('/').ifBlank { "index.html" },
                                                    rawSource = rawHtml,
                                                    logs = runtimeLogs.toList()
                                                )
                                            },
                                            modifier = Modifier.size(42.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.AutoFixHigh,
                                                contentDescription = "Fix errors in chat",
                                                tint = Color(0xFF38BDF8),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            isExpandedControl = false
                                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, "$gameTitle.html")
                                                putExtra(
                                                    Intent.EXTRA_TEXT,
                                                    if (rawHtml.isNotBlank()) rawHtml else gamePath
                                                )
                                            }
                                            runCatching { startActivity(Intent.createChooser(sendIntent, "Share $gameTitle")) }
                                        },
                                        modifier = Modifier.size(42.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Share,
                                            contentDescription = "Share app source",
                                            tint = Color.White.copy(alpha = 0.92f),
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = { finish() },
                                        modifier = Modifier.size(42.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Close app",
                                            tint = Color(0xFFFCA5A5),
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Generous invisible edge hit area around the slim 5dp capsule tab
                        Box(
                            contentAlignment = Alignment.CenterEnd,
                            modifier = Modifier
                                .width(24.dp)
                                .height(64.dp)
                                .alpha(handleAlpha)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { isExpandedControl = !isExpandedControl }
                                .testTag("app_window_aio_pill")
                        ) {
                            Surface(
                                shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp),
                                color = when {
                                    isExpandedControl -> Color(0xFF38BDF8)
                                    runtimeErrors.isNotEmpty() -> Color(0xFFEF4444)
                                    else -> Color(0xD9F8FAFC)
                                },
                                border = BorderStroke(0.75.dp, Color(0x8005070E)),
                                shadowElevation = 3.dp,
                                modifier = Modifier
                                    .width(if (isExpandedControl) 7.dp else 5.dp)
                                    .height(48.dp)
                            ) {}
                        }
                    }
                    }

                    // Native fullscreen host for HTML5 <video> custom view
                    val videoHostView = customVideoView
                    if (videoHostView != null) {
                        AndroidView(
                            factory = { ctx ->
                                FrameLayout(ctx).apply {
                                    setBackgroundColor(android.graphics.Color.BLACK)
                                    (videoHostView.parent as? ViewGroup)?.removeView(videoHostView)
                                    addView(
                                        videoHostView,
                                        ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (showInstallWizard && !isRemoteUrl && preparedHtml.isNotBlank()) {
                        val safeHash = currentAppScope.takeIf { it.isNotBlank() && it != "default" }
                            ?: CreationThumbnailStore.contentHash(rawHtml)
                        AppInstallWizardDialog(
                            initialTitle = gameTitle,
                            contentHash = safeHash,
                            compiledHtml = preparedHtml,
                            sourceThumbFile = thumbPath.takeIf { it.isNotBlank() }?.let { File(it) },
                            onResultToast = { msg -> snapshotToast = msg },
                            onDismiss = { showInstallWizard = false }
                        )
                    }

                    if (showConsoleDialog) {
                        val consoleSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                        ModalBottomSheet(
                            onDismissRequest = { showConsoleDialog = false },
                            sheetState = consoleSheetState,
                            modifier = Modifier.testTag("runtime_console_sheet")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .padding(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Runtime Console",
                                            fontFamily = SpaceGroteskFamily,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (runtimeErrors.isEmpty()) {
                                                splashStallWarning ?: "No runtime errors captured"
                                            } else {
                                                "${runtimeErrors.size} unique error(s) mapped to symbols"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { showConsoleDialog = false },
                                        modifier = Modifier.size(48.dp).testTag("runtime_console_close_btn")
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "Close runtime console")
                                    }
                                }

                                HorizontalDivider()

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 360.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (runtimeErrors.isEmpty() && runtimeLogs.isEmpty() && splashStallWarning == null) {
                                        Text(
                                            text = "No console errors or logs captured yet.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        runtimeErrors.forEach { errMsg ->
                                            val count = runtimeErrorCounts[errMsg] ?: 1
                                            val mapped = AioStaticValidator.mapErrorToSymbol(
                                                filePath = gamePath.ifBlank { "index.html" },
                                                rawContent = rawHtml.ifBlank { preparedHtml },
                                                errorText = errMsg,
                                                radius = 3
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = mapped?.let { "Symbol: ${it.symbolName} · L${it.lineNumber}" } ?: "Runtime Error",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.error
                                                        )
                                                        if (count > 1) {
                                                            Text(
                                                                text = "×$count",
                                                                fontFamily = JetBrainsMonoFamily,
                                                                fontSize = 10.sp,
                                                                color = MaterialTheme.colorScheme.error
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = errMsg,
                                                        fontFamily = JetBrainsMonoFamily,
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    if (mapped != null && mapped.snippet.isNotBlank()) {
                                                        Text(
                                                            text = mapped.snippet,
                                                            fontFamily = JetBrainsMonoFamily,
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        val plainLogs = runtimeLogs.filterNot { it.startsWith("ERR:") || it.startsWith("ERR (") }
                                        if (plainLogs.isNotEmpty()) {
                                            plainLogs.takeLast(30).forEach { line ->
                                                Text(
                                                    text = line,
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontSize = 10.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (runtimeLogs.isNotEmpty() || runtimeErrors.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = {
                                                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                if (cm != null) {
                                                    val payload = (runtimeErrors + runtimeLogs).distinct().joinToString("\n")
                                                    cm.setPrimaryClip(ClipData.newPlainText("$gameTitle Runtime Console", payload))
                                                    snapshotToast = "Console report copied"
                                                } else {
                                                    snapshotToast = "Clipboard unavailable"
                                                }
                                            },
                                            modifier = Modifier.testTag("app_console_copy_btn")
                                        ) {
                                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Copy")
                                        }
                                        TextButton(onClick = {
                                            runtimeLogs.clear()
                                            runtimeErrors.clear()
                                            runtimeErrorCounts.clear()
                                            splashStallWarning = null
                                        }) {
                                            Text("Clear")
                                        }
                                    }
                                    Spacer(Modifier.weight(1f))
                                    if ((runtimeErrors.isNotEmpty() || splashStallWarning != null) && !isRemoteUrl) {
                                        FilledTonalButton(
                                            onClick = {
                                                showConsoleDialog = false
                                                val errPayload = if (runtimeErrors.isNotEmpty()) {
                                                    runtimeErrors.toList()
                                                } else {
                                                    listOfNotNull(splashStallWarning)
                                                }
                                                sendFixToChatAndClose(
                                                    gameTitle = gameTitle,
                                                    errors = errPayload,
                                                    sourceFile = gamePath.substringAfterLast('/').ifBlank { "index.html" },
                                                    rawSource = rawHtml,
                                                    logs = runtimeLogs.toList()
                                                )
                                            },
                                            modifier = Modifier.testTag("app_console_fix_in_chat_btn")
                                        ) {
                                            Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text("Fix in Chat")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (jsAlertText != null) {
                        AlertDialog(
                            onDismissRequest = {
                                jsAlertResult?.confirm()
                                jsAlertResult = null
                                jsAlertText = null
                            },
                            title = { Text(gameTitle, fontFamily = SpaceGroteskFamily) },
                            text = { Text(jsAlertText.orEmpty()) },
                            confirmButton = {
                                TextButton(onClick = {
                                    jsAlertResult?.confirm()
                                    jsAlertResult = null
                                    jsAlertText = null
                                }) { Text("OK") }
                            }
                        )
                    }

                    if (jsConfirmText != null) {
                        AlertDialog(
                            onDismissRequest = {
                                jsConfirmResult?.cancel()
                                jsConfirmResult = null
                                jsConfirmText = null
                            },
                            title = { Text(gameTitle, fontFamily = SpaceGroteskFamily) },
                            text = { Text(jsConfirmText.orEmpty()) },
                            confirmButton = {
                                TextButton(onClick = {
                                    jsConfirmResult?.confirm()
                                    jsConfirmResult = null
                                    jsConfirmText = null
                                }) { Text("OK") }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    jsConfirmResult?.cancel()
                                    jsConfirmResult = null
                                    jsConfirmText = null
                                }) { Text("Cancel") }
                            }
                        )
                    }

                    if (jsPromptText != null) {
                        AlertDialog(
                            onDismissRequest = {
                                jsPromptResult?.cancel()
                                jsPromptResult = null
                                jsPromptText = null
                            },
                            title = { Text(gameTitle, fontFamily = SpaceGroteskFamily) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!jsPromptText.isNullOrBlank()) {
                                        Text(jsPromptText.orEmpty())
                                    }
                                    OutlinedTextField(
                                        value = jsPromptDraft,
                                        onValueChange = { jsPromptDraft = it },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    jsPromptResult?.confirm(jsPromptDraft)
                                    jsPromptResult = null
                                    jsPromptText = null
                                }) { Text("OK") }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    jsPromptResult?.cancel()
                                    jsPromptResult = null
                                    jsPromptText = null
                                }) { Text("Cancel") }
                            }
                        )
                    }

                    pendingWebPermission?.let { perm ->
                        val capLabels = perm.resources.map { res ->
                            when (res) {
                                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> "Microphone"
                                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> "Camera"
                                else -> res
                            }
                        }.distinct().joinToString(" and ")
                        AlertDialog(
                            onDismissRequest = {
                                perm.request.deny()
                                pendingWebPermission = null
                            },
                            title = { Text("Allow $capLabels Access?", fontFamily = SpaceGroteskFamily) },
                            text = { Text("${perm.originLabel} is requesting access to $capLabels.") },
                            confirmButton = {
                                TextButton(onClick = {
                                    perm.request.grant(perm.resources.toTypedArray())
                                    pendingWebPermission = null
                                }) { Text("Allow") }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    perm.request.deny()
                                    pendingWebPermission = null
                                }) { Text("Deny") }
                            }
                        )
                    }

                    pendingDownloadConfirm?.let { dl ->
                        AlertDialog(
                            onDismissRequest = { pendingDownloadConfirm = null },
                            title = { Text("Download File?", fontFamily = SpaceGroteskFamily) },
                            text = {
                                Text("Save ${dl.fileName} from ${dl.host}${dl.mimeType?.let { " ($it)" }.orEmpty()}?")
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    pendingDownloadConfirm = null
                                    runCatching {
                                        val dm = getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                                        if (dm == null) {
                                            snapshotToast = "Download manager unavailable"
                                        } else {
                                            val req = DownloadManager.Request(Uri.parse(dl.url)).apply {
                                                if (!dl.mimeType.isNullOrBlank()) setMimeType(dl.mimeType)
                                                if (!dl.userAgent.isNullOrBlank()) addRequestHeader("User-Agent", dl.userAgent)
                                                setTitle(dl.fileName)
                                                setDescription("Downloading from $currentTitle")
                                                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, dl.fileName)
                                            }
                                            dm.enqueue(req)
                                            snapshotToast = "Downloading ${dl.fileName}"
                                        }
                                    }.onFailure {
                                        snapshotToast = "Unable to start download"
                                    }
                                }) { Text("Download") }
                            },
                            dismissButton = {
                                TextButton(onClick = { pendingDownloadConfirm = null }) { Text("Cancel") }
                            }
                        )
                    }

                    pendingExternalLink?.let { ext ->
                        AlertDialog(
                            onDismissRequest = { pendingExternalLink = null },
                            title = { Text("Open External Link?", fontFamily = SpaceGroteskFamily) },
                            text = {
                                Text("Leave AIO sandbox and open (${ext.scheme}):\n${ext.uri}")
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    pendingExternalLink = null
                                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, ext.uri)) }
                                }) { Text("Open") }
                            },
                            dismissButton = {
                                TextButton(onClick = { pendingExternalLink = null }) { Text("Cancel") }
                            }
                        )
                    }
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && immersiveEnabled) {
            configureFullscreenWindow(hideSystemBars = true)
        }
    }

    override fun onPause() {
        val wv = activeWebView
        val path = currentThumbPath
        if (wv != null && path.isNotBlank() && !File(path).exists() && wv.width >= 64 && wv.height >= 64) {
            runCatching { captureWebViewThumbnail(wv, path) { _, _ -> } }
        }
        sensorManager?.unregisterListener(sensorListener)
        wv?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        activeWebView?.onResume()
        val mgr = sensorManager
        if (mgr != null && activeSensors.isNotEmpty()) {
            activeSensors.values.forEach { (androidType, _) ->
                mgr.getDefaultSensor(androidType)?.let { s ->
                    mgr.registerListener(sensorListener, s, SensorManager.SENSOR_DELAY_GAME)
                }
            }
        }
    }

    override fun onDestroy() {
        toastSink = null
        sensorManager?.unregisterListener(sensorListener)
        activeSensors.clear()
        filePathCallback?.onReceiveValue(null)
        filePathCallback = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        customVideoView = null
        pendingReplyProxies.clear()
        activeWebView?.apply {
            stopLoading()
            loadUrl("about:blank")
            clearHistory()
            removeAllViews()
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                runCatching { WebViewCompat.removeWebMessageListener(this, "__aioNativeBridgePort") }
            }
            destroy()
        }
        activeWebView = null
        ioExecutor.shutdown()
        super.onDestroy()
    }

    private fun configureFullscreenWindow(hideSystemBars: Boolean) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hideSystemBars) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun applyTaskDescription(title: String, bitmap: Bitmap?) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val desc = ActivityManager.TaskDescription.Builder()
                    .setLabel(title)
                    .build()
                setTaskDescription(desc)
            } else {
                @Suppress("DEPRECATION")
                setTaskDescription(ActivityManager.TaskDescription(title, bitmap))
            }
        }
    }

    private fun injectWindowRuntimeBridge(html: String, scopeName: String = currentAppScope): String {
        if (html.contains("window.__AIO_BRIDGE_READY__")) return html
        val initialVpJson = buildViewportJson(activeWebView)
        val initialPrefsJson = runCatching {
            val obj = JSONObject()
            bridgePrefs(scopeName).all.forEach { (k, v) ->
                if (v is String && v.length <= 250_000) obj.put(k, v)
            }
            obj.toString()
        }.getOrDefault("{}")
        val initialDiagnosticsJson = runCatching { buildDeviceDiagnosticsJson() }.getOrDefault("{}")
        val initialMediaPerm = runCatching { MediaLibraryManager.hasAudioPermission(this) }.getOrDefault(false)
        val initialMediaStateJson = runCatching { MediaPlaybackBus.state.value.toJsonString() }.getOrDefault("{\"isPlaying\":false,\"currentTrack\":null}")
        val bridgeScript = """
            <script data-aio-runtime="bridge">
            (function(){
              if (window.__AIO_BRIDGE_READY__) return;
              window.__AIO_BRIDGE_READY__ = true;
              var initVp = $initialVpJson;
              window.__AIO_VIEWPORT__ = initVp;
              var _prefsCache = $initialPrefsJson || {};
              var _diagnosticsCache = $initialDiagnosticsJson || {};
              var _mediaHasPerm = ${if (initialMediaPerm) "true" else "false"};
              var _mediaStateCache = $initialMediaStateJson || { isPlaying: false, currentTrack: null };
              var _clipCache = '';
              try {
                var rootEl = document.documentElement;
                if (rootEl && initVp.width > 0 && initVp.height > 0) {
                  rootEl.style.setProperty('--aio-vw', initVp.width + 'px');
                  rootEl.style.setProperty('--aio-vh', initVp.height + 'px');
                  rootEl.style.setProperty('--aio-dpr', String(initVp.dpr || 1));
                  rootEl.style.setProperty('--aio-safe-top', (initVp.safeTop || 0) + 'px');
                  rootEl.style.setProperty('--aio-safe-bottom', (initVp.safeBottom || 0) + 'px');
                }
              } catch(_) {}

              var _cbSeq = 0, _pending = {}, _mediaListeners = [], _sensorListeners = {};
              var _port = window.__aioNativeBridgePort || null;
              if (_port) {
                _port.onmessage = function(ev) {
                  try {
                    var msg = typeof ev.data === 'string' ? JSON.parse(ev.data) : ev.data;
                    if (msg && msg.id && _pending[msg.id]) {
                      var resolve = _pending[msg.id];
                      delete _pending[msg.id];
                      resolve(msg.ok ? msg.result : null);
                    }
                  } catch(_) {}
                };
              }

              window.__aioResolvePromise = function(id, val) {
                var r = _pending[id];
                if (r) { delete _pending[id]; try { r(val); } catch(_) {} }
              };
              window.__aioOnMediaState = function(stateObj) {
                _mediaStateCache = stateObj || _mediaStateCache;
                for (var i = 0; i < _mediaListeners.length; i++) {
                  try { _mediaListeners[i](stateObj); } catch(_) {}
                }
              };
              window.__aioOnSensorData = function(typeKey, values) {
                var list = _sensorListeners[typeKey] || [];
                for (var i = 0; i < list.length; i++) {
                  try { list[i](values); } catch(_) {}
                }
              };

              function callNative(method, args) {
                return new Promise(function(resolve) {
                  var port = window.__aioNativeBridgePort || _port;
                  if (!port || typeof port.postMessage !== 'function') {
                    resolve(null);
                    return;
                  }
                  var id = 'cb_' + (++_cbSeq) + '_' + Date.now();
                  _pending[id] = resolve;
                  try {
                    var parsedArgs = (typeof args === 'string') ? (args ? JSON.parse(args) : {}) : (args || {});
                    port.postMessage(JSON.stringify({ id: id, method: String(method || ''), args: parsedArgs }));
                  } catch(_) {
                    delete _pending[id];
                    resolve(null);
                  }
                });
              }

              window.AIOBridge = {
                isAvailable: !!_port,
                callNative: callNative
              };

              var aioApi = {
                isNative: true,
                callNative: callNative,
                haptic: function(style) {
                  callNative('haptic', { style: String(style || 'light') });
                },
                setOrientation: function(mode) {
                  callNative('setOrientation', { mode: String(mode || 'auto') });
                },
                keepScreenOn: function(enabled) {
                  callNative('keepScreenOn', { enabled: !!enabled });
                },
                saveData: function(key, value) {
                  var k = String(key);
                  var serialized = (typeof value === 'string') ? value : JSON.stringify(value);
                  _prefsCache[k] = String(serialized);
                  callNative('saveData', { key: k, value: String(serialized) });
                  try { window.localStorage.setItem(k, String(serialized)); return true; } catch(_) { return true; }
                },
                loadData: function(key, fallback) {
                  var k = String(key);
                  if (Object.prototype.hasOwnProperty.call(_prefsCache, k)) {
                    return _prefsCache[k];
                  }
                  try {
                    var v = window.localStorage.getItem(k);
                    return v === null ? (fallback === undefined ? null : fallback) : v;
                  } catch(_) { return (fallback === undefined ? null : fallback); }
                },
                loadJson: function(key, fallback) {
                  var raw = aioApi.loadData(key, null);
                  if (raw === null || raw === '') return (fallback === undefined ? null : fallback);
                  try { return JSON.parse(raw); } catch(_) { return (fallback === undefined ? null : fallback); }
                },
                removeData: function(key) {
                  var k = String(key);
                  delete _prefsCache[k];
                  callNative('removeData', { key: k });
                  try { window.localStorage.removeItem(k); } catch(_) {}
                },
                listKeys: function() {
                  return Object.keys(_prefsCache).sort();
                },
                getViewport: function() {
                  callNative('getViewport', {}).then(function(vp){
                    if (vp && vp.width > 0) window.__AIO_VIEWPORT__ = vp;
                  });
                  return window.__AIO_VIEWPORT__ || {
                    width: window.innerWidth || 360,
                    height: window.innerHeight || 720,
                    dpr: window.devicePixelRatio || 1,
                    orientation: (window.innerWidth >= window.innerHeight) ? 'landscape' : 'portrait',
                    safeTop: 0,
                    safeBottom: 0
                  };
                },
                toast: function(msg) {
                  callNative('toast', { message: String(msg || '') });
                },
                share: function(title, text) {
                  callNative('share', { title: String(title || ''), text: String(text || '') });
                },
                print: function(title) {
                  return callNative('printDocument', { title: String(title || '') }).then(function(ok){ return !!ok; });
                },
                close: function() {
                  callNative('close', {});
                }
              };

              function _dbKey(col) { return '__aio_db_' + String(col || 'items').replace(/[^a-zA-Z0-9_-]/g, '_'); }
              aioApi.db = {
                list: function(col) {
                  var arr = aioApi.loadJson(_dbKey(col), []);
                  return Array.isArray(arr) ? arr : [];
                },
                get: function(col, id) {
                  var list = aioApi.db.list(col);
                  var target = String(id || '');
                  for (var i = 0; i < list.length; i++) {
                    if (list[i] && String(list[i].id) === target) return list[i];
                  }
                  return null;
                },
                upsert: function(col, doc) {
                  var list = aioApi.db.list(col).slice();
                  var item = Object.assign({}, doc || {});
                  if (!item.id) item.id = 'id_' + Date.now() + '_' + Math.floor(Math.random() * 10000);
                  item.updatedAt = Date.now();
                  var idx = -1;
                  for (var i = 0; i < list.length; i++) {
                    if (list[i] && String(list[i].id) === String(item.id)) { idx = i; break; }
                  }
                  if (idx >= 0) list[idx] = item; else list.unshift(item);
                  aioApi.saveData(_dbKey(col), list);
                  return item;
                },
                remove: function(col, id) {
                  var list = aioApi.db.list(col);
                  var target = String(id || '');
                  var next = list.filter(function(x){ return !x || String(x.id) !== target; });
                  aioApi.saveData(_dbKey(col), next);
                  return next.length !== list.length;
                },
                replaceAll: function(col, items) {
                  var arr = Array.isArray(items) ? items : [];
                  aioApi.saveData(_dbKey(col), arr);
                  return arr;
                },
                clear: function(col) {
                  aioApi.removeData(_dbKey(col));
                  return true;
                }
              };

              aioApi.media = {
                hasPermission: function() {
                  callNative('mediaHasPermission', {}).then(function(ok){ _mediaHasPerm = !!ok; });
                  return _mediaHasPerm;
                },
                requestPermission: function() {
                  return callNative('mediaRequestPermission', {}).then(function(ok){
                    _mediaHasPerm = !!ok;
                    return _mediaHasPerm;
                  });
                },
                scanLibrary: function() {
                  return callNative('mediaScanLibrary', {}).then(function(res){
                    return res || { permissionGranted: false, tracks: [] };
                  });
                },
                searchOnline: function(query) {
                  return callNative('mediaSearchOnline', { query: String(query || '') }).then(function(res){
                    return res || { tracks: [] };
                  });
                },
                getLyrics: function(title, artist) {
                  return callNative('mediaGetLyrics', { title: String(title || ''), artist: String(artist || '') }).then(function(res){
                    return res || { found: false, syncedLyrics: '', plainLyrics: '' };
                  });
                },
                setQueue: function(tracks, startIndex) {
                  callNative('mediaSetQueueAndPlay', { queueJson: JSON.stringify(tracks || []), startIndex: Number(startIndex || 0) });
                },
                play: function(track) {
                  aioApi.media.setQueue([track], 0);
                },
                toggle: function() { callNative('mediaTogglePlayPause', {}); },
                pause: function() { callNative('mediaPause', {}); },
                resume: function() { callNative('mediaResume', {}); },
                next: function() { callNative('mediaNext', {}); },
                prev: function() { callNative('mediaPrev', {}); },
                seekTo: function(ms) { callNative('mediaSeekTo', { positionMs: Math.round(Number(ms || 0)) }); },
                setShuffle: function(on) { callNative('mediaSetShuffle', { enabled: !!on }); },
                setRepeat: function(mode) { callNative('mediaSetRepeat', { mode: String(mode || 'off') }); },
                getState: function() {
                  return callNative('mediaGetState', {}).then(function(res){
                    if (res) _mediaStateCache = res;
                    return res || _mediaStateCache || { isPlaying: false, currentTrack: null };
                  });
                },
                onStateChange: function(fn) {
                  if (typeof fn === 'function') _mediaListeners.push(fn);
                }
              };

              aioApi.sensors = {
                start: function(type, intervalMs, fn) {
                  var k = String(type || 'accelerometer').toLowerCase();
                  if (typeof intervalMs === 'function') { fn = intervalMs; intervalMs = 50; }
                  if (typeof fn === 'function') (_sensorListeners[k] = _sensorListeners[k] || []).push(fn);
                  callNative('sensorsStart', { type: k, intervalMs: Number(intervalMs || 50) });
                  return true;
                },
                stop: function(type) {
                  var k = String(type || 'all').toLowerCase();
                  if (k === 'all') _sensorListeners = {}; else delete _sensorListeners[k];
                  callNative('sensorsStop', { type: k });
                }
              };

              aioApi.device = {
                flashlight: function(on) {
                  return callNative('deviceFlashlight', { enabled: !!on });
                },
                adjustVolume: function(dir) {
                  return callNative('deviceAdjustVolume', { direction: String(dir || 'up') });
                },
                getVolume: function() {
                  return callNative('deviceGetVolume', {});
                },
                setVolume: function(percent) {
                  return callNative('deviceSetVolume', { percent: Math.round(Number(percent || 0)) });
                },
                getBattery: function() {
                  return callNative('deviceGetBattery', {});
                },
                getBrightness: function() {
                  return callNative('deviceGetBrightness', {});
                },
                setBrightness: function(level01) {
                  return callNative('deviceSetBrightness', { level: Number(level01) });
                },
                getDiagnostics: function() {
                  callNative('deviceGetDiagnostics', {}).then(function(d){ if (d) _diagnosticsCache = d; });
                  return _diagnosticsCache || {};
                },
                haptic: aioApi.haptic,
                setOrientation: aioApi.setOrientation,
                keepScreenOn: aioApi.keepScreenOn
              };

              aioApi.storage = {
                getStats: function() {
                  return callNative('storageGetStats', {});
                },
                clearAppCache: function() {
                  return callNative('storageClearAppCache', {});
                },
                openSystemStorage: function() {
                  return callNative('storageOpenSystemStorage', {});
                }
              };

              aioApi.apps = {
                listInstalled: function() {
                  return callNative('appsListInstalled', {});
                },
                getPermissions: function(packageName) {
                  return callNative('appsGetPermissions', { packageName: String(packageName || '') });
                },
                openSettings: function(packageName) {
                  return callNative('appsOpenSettings', { packageName: String(packageName || '') });
                }
              };

              aioApi.notify = {
                show: function(title, body) {
                  callNative('notifyShow', { title: String(title || ''), body: String(body || '') });
                  return true;
                },
                setAlarm: function(hr, min, label) {
                  callNative('notifySetAlarm', { hour: Number(hr || 0), minute: Number(min || 0), label: String(label || '') });
                },
                setTimer: function(sec, label) {
                  callNative('notifySetTimer', { seconds: Number(sec || 60), label: String(label || '') });
                }
              };

              aioApi.pickImage = function() {
                return callNative('pickImage', {});
              };

              aioApi.files = {
                save: function(name, mime, content) {
                  var cleanName = String(name || 'export.txt');
                  var cleanMime = String(mime || 'text/plain');
                  if (typeof Blob !== 'undefined' && (content instanceof Blob || content instanceof ArrayBuffer || ArrayBuffer.isView(content))) {
                    var blob = (content instanceof Blob) ? content : new Blob([content], { type: cleanMime });
                    return new Promise(function(resolve) {
                      try {
                        var fr = new FileReader();
                        fr.onloadend = function() {
                          callNative('filesSave', {
                            filename: cleanName,
                            mime: blob.type || cleanMime,
                            content: String(fr.result || '')
                          }).then(function(ok){ resolve(!!ok); });
                        };
                        fr.onerror = function() { resolve(false); };
                        fr.readAsDataURL(blob);
                      } catch(_) { resolve(false); }
                    });
                  }
                  return callNative('filesSave', {
                    filename: cleanName,
                    mime: cleanMime,
                    content: String(content || '')
                  }).then(function(ok){ return !!ok; });
                },
                open: function(accept) {
                  return callNative('filesOpen', { acceptMime: String(accept || '*/*') });
                }
              };

              aioApi.clipboard = {
                copy: function(text) {
                  var t = String(text || '');
                  _clipCache = t;
                  callNative('clipboardCopy', { text: t });
                },
                read: function() {
                  callNative('clipboardRead', {}).then(function(txt){ if (typeof txt === 'string') _clipCache = txt; });
                  return _clipCache;
                }
              };

              aioApi.requestPermission = function(perm) {
                return callNative('requestPermission', { permission: String(perm || '') }).then(function(ok){ return !!ok; });
              };

              window.AIO = aioApi;

              try {
                if (typeof navigator !== 'undefined') {
                  var nativeVib = function(pattern) {
                    if (typeof pattern === 'number') {
                      if (pattern <= 0) return true;
                      aioApi.haptic(String(Math.round(pattern)));
                      return true;
                    }
                    if (Array.isArray(pattern) && pattern.length > 0) {
                      var ms = Number(pattern[0]) || 18;
                      aioApi.haptic(String(Math.round(ms)));
                      return true;
                    }
                    aioApi.haptic('light');
                    return true;
                  };
                  Object.defineProperty(navigator, 'vibrate', { value: nativeVib, configurable: true });
                }
              } catch(_) {}

              window.addEventListener('error', function(e){
                try {
                  callNative('reportError', { message: (e.message || 'Script error') + ' (L' + (e.lineno || 0) + ')' });
                } catch(_) {}
              });
              window.addEventListener('unhandledrejection', function(e){
                try {
                  var r = e.reason ? (e.reason.message || String(e.reason)) : 'Promise rejected';
                  callNative('reportError', { message: r });
                } catch(_) {}
              });
              document.addEventListener('DOMContentLoaded', function(){
                requestAnimationFrame(function(){
                  if (window.AIO_APP_READY === undefined) window.AIO_APP_READY = true;
                });
              });
            })();
            </script>
        """.trimIndent()
        val headClose = html.indexOf("</head>", ignoreCase = true)
        return if (headClose >= 0) {
            html.substring(0, headClose) + "\n$bridgeScript\n" + html.substring(headClose)
        } else {
            "$bridgeScript\n$html"
        }
    }

    /**
     * Captures a crisp 16:9 downscaled screenshot of the live WebView (including hardware-accelerated
     * WebGL canvases on API 26+ via PixelCopy), rejecting solid/blank single-color frames.
     */
    private fun captureWebViewThumbnail(
        webView: WebView,
        destPath: String,
        onComplete: (Boolean, Bitmap?) -> Unit
    ) {
        val w = webView.width
        val h = webView.height
        if (w < 64 || h < 64) {
            onComplete(false, null)
            return
        }

        val targetW = 640
        val targetH = 360

        fun processAndSave(raw: Bitmap) {
            ioExecutor.execute {
                val ok = runCatching {
                    if (isMostlyUniformFrame(raw)) {
                        raw.recycle()
                        return@runCatching null
                    }
                    // Center-crop to 16:9 cleanly for storefront thumbnail
                    val desiredRatio = targetW.toFloat() / targetH.toFloat()
                    val srcRatio = raw.width.toFloat() / raw.height.toFloat()
                    val cropRect = if (srcRatio > desiredRatio) {
                        val cw = (raw.height * desiredRatio).roundToInt().coerceAtMost(raw.width)
                        val left = ((raw.width - cw) / 2).coerceAtLeast(0)
                        Rect(left, 0, left + cw, raw.height)
                    } else {
                        val ch = (raw.width / desiredRatio).roundToInt().coerceAtMost(raw.height)
                        // Bias slightly upward so game titles / app headers stay centered in the preview
                        val top = ((raw.height - ch) * 0.35f).roundToInt().coerceAtLeast(0)
                        Rect(0, top, raw.width, (top + ch).coerceAtMost(raw.height))
                    }
                    val cropped = Bitmap.createBitmap(
                        raw,
                        cropRect.left,
                        cropRect.top,
                        cropRect.width().coerceAtLeast(1),
                        cropRect.height().coerceAtLeast(1)
                    )
                    if (cropped != raw) raw.recycle()
                    val scaled = Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
                    if (scaled != cropped) cropped.recycle()

                    val outFile = File(destPath)
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.PNG, 92, fos)
                    }
                    scaled
                }.getOrNull()
                runOnUiThread { onComplete(ok != null, ok) }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val loc = IntArray(2)
                webView.getLocationInWindow(loc)
                val rect = Rect(loc[0], loc[1], loc[0] + w, loc[1] + h)
                val raw = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                PixelCopy.request(
                    window,
                    rect,
                    raw,
                    { result ->
                        if (result == PixelCopy.SUCCESS) {
                            processAndSave(raw)
                        } else {
                            raw.recycle()
                            fallbackSoftwareCapture(webView, ::processAndSave) { onComplete(false, null) }
                        }
                    },
                    Handler(Looper.getMainLooper())
                )
            }.onFailure {
                fallbackSoftwareCapture(webView, ::processAndSave) { onComplete(false, null) }
            }
        } else {
            fallbackSoftwareCapture(webView, ::processAndSave) { onComplete(false, null) }
        }
    }

    private fun fallbackSoftwareCapture(
        webView: WebView,
        onBitmap: (Bitmap) -> Unit,
        onFail: () -> Unit
    ) {
        val bmp = runCatching {
            val scale = (640f / webView.width.coerceAtLeast(1)).coerceAtMost(1f)
            val bw = (webView.width * scale).roundToInt().coerceAtLeast(64)
            val bh = (webView.height * scale).roundToInt().coerceAtLeast(64)
            Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b)
                c.scale(scale, scale)
                webView.draw(c)
            }
        }.getOrNull()
        if (bmp != null) onBitmap(bmp) else onFail()
    }

    private fun isMostlyUniformFrame(bitmap: Bitmap): Boolean {
        val bw = bitmap.width
        val bh = bitmap.height
        if (bw < 16 || bh < 16) return true
        val ref = bitmap.getPixel(bw / 2, bh / 2)
        val r0 = android.graphics.Color.red(ref)
        val g0 = android.graphics.Color.green(ref)
        val b0 = android.graphics.Color.blue(ref)
        var distinct = 0
        val grid = 8
        for (gy in 1 until grid) {
            for (gx in 1 until grid) {
                val p = bitmap.getPixel((bw * gx) / grid, (bh * gy) / grid)
                val diff = abs(android.graphics.Color.red(p) - r0) +
                    abs(android.graphics.Color.green(p) - g0) +
                    abs(android.graphics.Color.blue(p) - b0)
                if (diff > 28) distinct++
            }
        }
        return distinct < 4
    }
}
