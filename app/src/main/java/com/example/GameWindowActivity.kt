package com.example

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnLayout
import com.example.engine.ArkEngineBuilder
import com.example.engine.HomeShortcutInstaller
import com.example.engine.PendingCreationFixBus
import com.example.ui.components.ArtifactCategory
import com.example.ui.components.ArtifactClassifier
import com.example.ui.components.CreationThumbnailStore
import com.example.ui.theme.AioMobileTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import kotlinx.coroutines.delay
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

import androidx.compose.foundation.layout.height
import org.json.JSONArray
import org.json.JSONObject

class GameWindowActivity : ComponentActivity() {

    private var activeWebView: WebView? = null
    private var immersiveEnabled: Boolean = true
    private var currentTitle: String = "App"
    private var currentThumbPath: String = ""
    private var currentAppScope: String = "default"
    private var launchIntentState by mutableStateOf<Intent?>(null)
    private var lastLoadedKey: String? = null
    private var toastSink: ((String) -> Unit)? = null
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private inner class AioNativeRuntimeBridge(
        private val onError: (String) -> Unit
    ) {
        private fun prefs() = getSharedPreferences("aio_creation_$currentAppScope", Context.MODE_PRIVATE)

        @JavascriptInterface
        fun reportError(message: String) {
            if (message.isNotBlank()) onError(message.take(360))
        }

        @JavascriptInterface
        fun haptic(style: String?) {
            val normalized = (style ?: "light").trim().lowercase()
            runOnUiThread {
                triggerNativeHaptic(normalized)
            }
        }

        @JavascriptInterface
        fun setOrientation(mode: String?) {
            val normalized = (mode ?: "auto").trim().lowercase()
            runOnUiThread {
                applyRequestedOrientation(normalized)
            }
        }

        @JavascriptInterface
        fun keepScreenOn(enabled: Boolean) {
            runOnUiThread {
                if (enabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

        @JavascriptInterface
        fun saveData(key: String?, value: String?): Boolean {
            val k = key?.trim().orEmpty()
            if (k.isEmpty() || k.length > 128) return false
            val v = value ?: ""
            if (v.length > 2_000_000) return false
            return runCatching {
                prefs().edit().putString(k, v).apply()
                true
            }.getOrDefault(false)
        }

        @JavascriptInterface
        fun loadData(key: String?): String {
            val k = key?.trim().orEmpty()
            if (k.isEmpty()) return ""
            return runCatching { prefs().getString(k, "") ?: "" }.getOrDefault("")
        }

        @JavascriptInterface
        fun hasData(key: String?): Boolean {
            val k = key?.trim().orEmpty()
            if (k.isEmpty()) return false
            return runCatching { prefs().contains(k) }.getOrDefault(false)
        }

        @JavascriptInterface
        fun removeData(key: String?): Boolean {
            val k = key?.trim().orEmpty()
            if (k.isEmpty()) return false
            return runCatching {
                prefs().edit().remove(k).apply()
                true
            }.getOrDefault(false)
        }

        @JavascriptInterface
        fun listKeys(): String = runCatching {
            val arr = JSONArray()
            prefs().all.keys.sorted().forEach { arr.put(it) }
            arr.toString()
        }.getOrDefault("[]")

        @JavascriptInterface
        fun getViewport(): String = buildViewportJson(activeWebView)

        @JavascriptInterface
        fun toast(message: String?) {
            val clean = message?.trim().orEmpty().take(120)
            if (clean.isEmpty()) return
            runOnUiThread {
                toastSink?.invoke(clean)
            }
        }

        @JavascriptInterface
        fun share(title: String?, text: String?) {
            val body = text?.trim().orEmpty()
            if (body.isEmpty()) return
            val subject = title?.trim().orEmpty().ifBlank { currentTitle }
            runOnUiThread {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                runCatching { startActivity(Intent.createChooser(sendIntent, "Share $subject")) }
            }
        }

        @JavascriptInterface
        fun close() {
            runOnUiThread { finish() }
        }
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
        val cssW = (pxW / dpr).roundToInt().coerceAtLeast(1)
        val cssH = (pxH / dpr).roundToInt().coerceAtLeast(1)
        val orientation = if (cssW >= cssH) "landscape" else "portrait"
        var safeTop = 0
        var safeBottom = 0
        if (!immersiveEnabled && webView != null) {
            val insets = androidx.core.view.ViewCompat.getRootWindowInsets(webView)
                ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            if (insets != null) {
                safeTop = (insets.top / dpr).roundToInt()
                safeBottom = (insets.bottom / dpr).roundToInt()
            }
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
        loadKey: String
    ) {
        val dispatchLoad = {
            if (!isFinishing && !isDestroyed) {
                lastLoadedKey = loadKey
                if (isRemoteUrl) {
                    webView.loadUrl(gamePath)
                } else {
                    // Use local HTTPS origin so localStorage, ES modules, WebGL2, and Audio work cleanly
                    webView.loadDataWithBaseURL(
                        ArkEngineBuilder.ARK_ORIGIN_BASE_URL,
                        preparedHtml,
                        "text/html",
                        "utf-8",
                        null
                    )
                }
            }
        }
        if (webView.width > 0 && webView.height > 0) {
            dispatchLoad()
        } else {
            webView.doOnLayout { dispatchLoad() }
        }
    }

    private fun sendFixToChatAndClose(gameTitle: String, errors: List<String>) {
        val details = errors.filter { it.isNotBlank() }.take(6).joinToString("\n")
        val prompt = buildString {
            append("Fix these runtime errors in \"$gameTitle\" and return the complete working creation:")
            if (details.isNotBlank()) {
                append("\n\n")
                append(details)
            }
        }
        PendingCreationFixBus.enqueue(prompt)
        runCatching {
            val backIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(backIntent)
        }
        finish()
    }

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
            AioMobileTheme {
                val activeIntent = launchIntentState ?: intent
                val gamePath = activeIntent.getStringExtra("EXTRA_GAME_PATH") ?: ""
                val gameTitle = activeIntent.getStringExtra("EXTRA_GAME_TITLE")?.ifBlank { "App" } ?: "App"
                val thumbPath = activeIntent.getStringExtra("EXTRA_THUMB_PATH").orEmpty()
                val appHash = activeIntent.getStringExtra("EXTRA_APP_HASH").orEmpty()
                val rawCategoryExtra = activeIntent.getStringExtra("EXTRA_ARTIFACT_CATEGORY").orEmpty()
                val loadKey = "$gamePath|$appHash|$gameTitle"

                val isRemoteUrl = remember(gamePath) {
                    gamePath.startsWith("http://", ignoreCase = true) ||
                        gamePath.startsWith("https://", ignoreCase = true)
                }
                val rawHtml = remember(loadKey) {
                    if (!isRemoteUrl && gamePath.isNotEmpty()) {
                        val f = File(gamePath)
                        if (f.exists()) runCatching { f.readText(Charsets.UTF_8) }.getOrElse { "" } else ""
                    } else ""
                }
                val preparedHtml = remember(loadKey, rawHtml) {
                    if (rawHtml.isNotBlank()) {
                        injectWindowRuntimeBridge(ArkEngineBuilder.ensurePlayableHtml(rawHtml))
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
                val isContextualBarMedium = artifactCategory == ArtifactCategory.WEBSITE ||
                    artifactCategory == ArtifactCategory.DOCUMENT

                LaunchedEffect(loadKey, preparedHtml, thumbPath, appHash) {
                    currentTitle = gameTitle
                    currentThumbPath = thumbPath
                    currentAppScope = appHash.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank {
                        gameTitle.hashCode().toUInt().toString(16)
                    }
                    extractDeclaredOrientation(preparedHtml)?.let { declared ->
                        applyRequestedOrientation(declared)
                    }
                }

                var isExpandedControl by remember { mutableStateOf(false) }
                var showContextualBar by remember(loadKey) { mutableStateOf(isContextualBarMedium) }
                var desktopWidePreview by remember(loadKey) { mutableStateOf(false) }
                var isImmersive by remember(loadKey) { mutableStateOf(!isContextualBarMedium) }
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
                var isLoading by remember(loadKey) { mutableStateOf(true) }
                var loadError by remember(loadKey) { mutableStateOf<String?>(null) }
                var showConsoleDialog by remember { mutableStateOf(false) }
                var snapshotToast by remember { mutableStateOf<String?>(null) }
                var handleOffsetY by remember { mutableFloatStateOf(0f) }
                var handleIdleDimmed by remember { mutableStateOf(false) }
                val runtimeLogs = remember(loadKey) { mutableStateListOf<String>() }
                val runtimeErrors = remember(loadKey) { mutableStateListOf<String>() }

                LaunchedEffect(Unit) {
                    toastSink = { msg -> snapshotToast = msg }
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

                BackHandler {
                    val wv = activeWebView
                    if (isExpandedControl) {
                        isExpandedControl = false
                    } else if (wv?.canGoBack() == true) {
                        wv.goBack()
                    } else {
                        finish()
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF05070E))
                        .testTag("standalone_app_window")
                ) {
                    if (isContextualBarMedium && showContextualBar) {
                        Surface(
                            color = Color(0xFF0B101D),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.09f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .testTag("contextual_medium_bar")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                IconButton(
                                    onClick = { finish() },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Close viewer",
                                        tint = Color.White.copy(alpha = 0.88f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Surface(
                                    color = if (artifactCategory == ArtifactCategory.WEBSITE) Color(0xFF1E3A8A) else Color(0xFF1F2937),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = artifactCategory.badge,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = if (artifactCategory == ArtifactCategory.WEBSITE) {
                                        if (isRemoteUrl) gamePath.removePrefix("https://").removePrefix("http://") else "aio://${gameTitle.lowercase().replace(' ', '-')}.site"
                                    } else {
                                        gameTitle
                                    },
                                    fontFamily = if (artifactCategory == ArtifactCategory.WEBSITE) JetBrainsMonoFamily else SpaceGroteskFamily,
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.90f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (artifactCategory == ArtifactCategory.WEBSITE) {
                                    TextButton(
                                        onClick = {
                                            val nextWide = !desktopWidePreview
                                            desktopWidePreview = nextWide
                                            activeWebView?.evaluateJavascript(
                                                if (nextWide) {
                                                    "document.querySelector('meta[name=viewport]')?.setAttribute('content','width=1024');document.documentElement.style.zoom='0.52';window.dispatchEvent(new Event('resize'));"
                                                } else {
                                                    "document.querySelector('meta[name=viewport]')?.setAttribute('content','width=device-width,initial-scale=1,viewport-fit=cover');document.documentElement.style.zoom='1';window.dispatchEvent(new Event('resize'));"
                                                },
                                                null
                                            )
                                        },
                                        modifier = Modifier.testTag("website_width_toggle_btn")
                                    ) {
                                        Text(
                                            text = if (desktopWidePreview) "Wide" else "Mobile",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 11.sp,
                                            color = Color(0xFF38BDF8)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            runtimeErrors.clear()
                                            isLoading = true
                                            if (isRemoteUrl) activeWebView?.reload() else activeWebView?.loadDataWithBaseURL(
                                                ArkEngineBuilder.ARK_ORIGIN_BASE_URL,
                                                preparedHtml,
                                                "text/html",
                                                "utf-8",
                                                null
                                            )
                                        },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = "Reload", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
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
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = "Share document", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(17.dp))
                                    }
                                    IconButton(
                                        onClick = { showContextualBar = false },
                                        modifier = Modifier.size(38.dp).testTag("doc_focus_fullscreen_btn")
                                    ) {
                                        Icon(Icons.Outlined.Fullscreen, contentDescription = "Hide bar", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                                    }
                                }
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
                                    setBackgroundColor(android.graphics.Color.parseColor("#05070E"))
                                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
                                    }
                                    isFocusable = true
                                    isFocusableInTouchMode = true
                                    overScrollMode = View.OVER_SCROLL_NEVER

                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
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
                                    settings.mediaPlaybackRequiresUserGesture = false
                                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.mixedContentMode = if (isRemoteUrl) {
                                        WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    } else {
                                        WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    }
                                    @Suppress("DEPRECATION")
                                    settings.databaseEnabled = !isRemoteUrl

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

                                    if (!isRemoteUrl) {
                                        addJavascriptInterface(
                                            AioNativeRuntimeBridge { msg ->
                                                runOnUiThread {
                                                    val lower = msg.lowercase()
                                                    val benign = lower.contains("resizeobserver loop") ||
                                                        lower.contains("favicon") ||
                                                        lower.contains("audiocontext was not allowed to start") ||
                                                        lower.contains("play() request was interrupted")
                                                    if (!benign && runtimeErrors.size < 30 && msg !in runtimeErrors) {
                                                        runtimeErrors.add(msg)
                                                    }
                                                    if (runtimeLogs.size < 80) runtimeLogs.add("ERR: $msg")
                                                }
                                            },
                                            "__aioNativeBridge"
                                        )
                                    }

                                    webChromeClient = object : WebChromeClient() {
                                        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                            val cm = consoleMessage ?: return super.onConsoleMessage(consoleMessage)
                                            val rawText = cm.message().orEmpty()
                                            val entry = "[${cm.messageLevel()}] $rawText (L${cm.lineNumber()})"
                                            runOnUiThread {
                                                if (runtimeLogs.size < 80) runtimeLogs.add(entry)
                                                if (cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                                    val lower = rawText.lowercase()
                                                    val benign = lower.contains("resizeobserver loop") ||
                                                        lower.contains("favicon") ||
                                                        lower.contains("audiocontext was not allowed to start") ||
                                                        lower.contains("play() request was interrupted")
                                                    if (!benign) {
                                                        val shortMsg = "$rawText (L${cm.lineNumber()})"
                                                        if (runtimeErrors.size < 30 && shortMsg !in runtimeErrors) {
                                                            runtimeErrors.add(shortMsg)
                                                        }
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
                                            if (!isRemoteUrl && request.isForMainFrame) {
                                                val urlStr = targetUri.toString()
                                                val isLocalSandbox = urlStr.startsWith(ArkEngineBuilder.ARK_ORIGIN_BASE_URL) ||
                                                    scheme == "about" || scheme == "data" || scheme == "blob"
                                                if (!isLocalSandbox) {
                                                    if (scheme == "http" || scheme == "https") {
                                                        runCatching {
                                                            startActivity(Intent(Intent.ACTION_VIEW, targetUri))
                                                        }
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
                                            val path = request?.url?.path?.lowercase().orEmpty()
                                            if (path.endsWith("/favicon.ico") || path.endsWith("/favicon.png")) {
                                                return WebResourceResponse(
                                                    "image/x-icon",
                                                    "UTF-8",
                                                    ByteArrayInputStream(ByteArray(0))
                                                )
                                            }
                                            return super.shouldInterceptRequest(view, request)
                                        }

                                        override fun onPageCommitVisible(view: WebView?, url: String?) {
                                            super.onPageCommitVisible(view, url)
                                            isLoading = false
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            isLoading = false
                                            // Inject real native WebView bounds + heal collapsed canvases/overflow
                                            pushNativeViewportToWebView(view)
                                            view?.postDelayed({ pushNativeViewportToWebView(view) }, 160L)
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

                                    loadWhenSized(this, isRemoteUrl, gamePath, preparedHtml, loadKey)
                                    activeWebView = this
                                }
                            },
                            update = { wv ->
                                if (lastLoadedKey != loadKey) {
                                    loadWhenSized(wv, isRemoteUrl, gamePath, preparedHtml, loadKey)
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

                    // Fatal main-frame error recovery card
                    if (loadError != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xEE05070E)),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                color = Color(0xFF0E1422),
                                border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(20.dp),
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
                                                sendFixToChatAndClose(gameTitle, errList)
                                            },
                                            modifier = Modifier.testTag("app_load_error_fix_btn")
                                        ) {
                                            Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Fix in Chat")
                                        }
                                        TextButton(onClick = {
                                            loadError = null
                                            runtimeErrors.clear()
                                            isLoading = true
                                            reloadCounter++
                                            activeWebView?.let { wv ->
                                                loadWhenSized(wv, isRemoteUrl, gamePath, preparedHtml, loadKey)
                                            }
                                        }) {
                                            Text("Reload")
                                        }
                                        TextButton(onClick = { finish() }) {
                                            Text("Close", color = Color.White.copy(alpha = 0.7f))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Non-blocking runtime JS error pill (bottom center) if console errors occur
                    if (runtimeErrors.isNotEmpty() && loadError == null) {
                        Surface(
                            color = Color(0xD91A0D12),
                            border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.50f)),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 12.dp)
                                .clip(RoundedCornerShape(999.dp))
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
                                    contentDescription = null,
                                    tint = Color(0xFFF87171),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "${runtimeErrors.size} script issue${if (runtimeErrors.size == 1) "" else "s"} · Inspect",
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
                            shape = RoundedCornerShape(999.dp)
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

                    // Slim edge-docked grab handle flush against the right edge at CenterEnd —
                    // never overlaps top-right Pause, Settings, or title headers in games/apps.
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
                                shape = RoundedCornerShape(22.dp),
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
                                            if (isRemoteUrl) {
                                                activeWebView?.reload()
                                            } else {
                                                activeWebView?.loadDataWithBaseURL(
                                                    ArkEngineBuilder.ARK_ORIGIN_BASE_URL,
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
                                                val safeHash = currentAppScope.takeIf { it.isNotBlank() && it != "default" }
                                                    ?: CreationThumbnailStore.contentHash(rawHtml)
                                                val res = HomeShortcutInstaller.pinCreation(
                                                    context = this@GameWindowActivity,
                                                    title = gameTitle,
                                                    contentHash = safeHash,
                                                    compiledHtml = preparedHtml,
                                                    sourceThumbFile = thumbPath.takeIf { it.isNotBlank() }?.let { File(it) }
                                                )
                                                snapshotToast = res.message
                                            },
                                            modifier = Modifier
                                                .size(42.dp)
                                                .testTag("app_window_pin_btn")
                                        ) {
                                            Icon(
                                                Icons.Outlined.AddToHomeScreen,
                                                contentDescription = "Pin to Home Screen",
                                                tint = Color.White.copy(alpha = 0.92f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    if (runtimeErrors.isNotEmpty() && !isRemoteUrl) {
                                        IconButton(
                                            onClick = {
                                                isExpandedControl = false
                                                sendFixToChatAndClose(gameTitle, runtimeErrors.toList())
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
                                shape = RoundedCornerShape(topStart = 999.dp, bottomStart = 999.dp),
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

                    if (showConsoleDialog) {
                        AlertDialog(
                            onDismissRequest = { showConsoleDialog = false },
                            title = { Text("Runtime Console", fontFamily = SpaceGroteskFamily) },
                            text = {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 280.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (runtimeLogs.isEmpty()) {
                                        Text(
                                            text = "No console errors or logs yet.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        runtimeLogs.forEach { line ->
                                            Text(
                                                text = line,
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 10.5.sp,
                                                color = if (line.startsWith("ERR:") || line.startsWith("[ERROR]")) {
                                                    Color(0xFFF87171)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (runtimeErrors.isNotEmpty() && !isRemoteUrl) {
                                        FilledTonalButton(
                                            onClick = {
                                                showConsoleDialog = false
                                                sendFixToChatAndClose(gameTitle, runtimeErrors.toList())
                                            },
                                            modifier = Modifier.testTag("app_console_fix_in_chat_btn")
                                        ) {
                                            Icon(Icons.Outlined.AutoFixHigh, null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text("Fix in Chat")
                                        }
                                    }
                                    TextButton(onClick = { showConsoleDialog = false }) { Text("Close") }
                                }
                            },
                            dismissButton = {
                                if (runtimeLogs.isNotEmpty()) {
                                    TextButton(onClick = {
                                        runtimeLogs.clear()
                                        runtimeErrors.clear()
                                    }) { Text("Clear") }
                                }
                            }
                        )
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
        wv?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        activeWebView?.onResume()
    }

    override fun onDestroy() {
        toastSink = null
        activeWebView?.apply {
            stopLoading()
            removeJavascriptInterface("__aioNativeBridge")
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

    private fun injectWindowRuntimeBridge(html: String): String {
        if (html.contains("window.__AIO_BRIDGE_READY__")) return html
        val initialVpJson = buildViewportJson(activeWebView)
        val bridgeScript = """
            <script>
            (function(){
              if (window.__AIO_BRIDGE_READY__) return;
              window.__AIO_BRIDGE_READY__ = true;
              var initVp = $initialVpJson;
              window.__AIO_VIEWPORT__ = initVp;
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

              function b() { return window.__aioNativeBridge || null; }
              var aioApi = {
                isNative: true,
                haptic: function(style) {
                  try { var nb = b(); if (nb && nb.haptic) nb.haptic(String(style || 'light')); } catch(_) {}
                },
                setOrientation: function(mode) {
                  try { var nb = b(); if (nb && nb.setOrientation) nb.setOrientation(String(mode || 'auto')); } catch(_) {}
                },
                keepScreenOn: function(enabled) {
                  try { var nb = b(); if (nb && nb.keepScreenOn) nb.keepScreenOn(!!enabled); } catch(_) {}
                },
                saveData: function(key, value) {
                  var serialized = (typeof value === 'string') ? value : JSON.stringify(value);
                  try {
                    var nb = b();
                    if (nb && nb.saveData) return !!nb.saveData(String(key), String(serialized));
                  } catch(_) {}
                  try { window.localStorage.setItem(String(key), String(serialized)); return true; } catch(_) { return false; }
                },
                loadData: function(key, fallback) {
                  try {
                    var nb = b();
                    if (nb && nb.hasData && nb.loadData) {
                      if (!nb.hasData(String(key))) return (fallback === undefined ? null : fallback);
                      return nb.loadData(String(key));
                    }
                  } catch(_) {}
                  try {
                    var v = window.localStorage.getItem(String(key));
                    return v === null ? (fallback === undefined ? null : fallback) : v;
                  } catch(_) { return (fallback === undefined ? null : fallback); }
                },
                loadJson: function(key, fallback) {
                  var raw = aioApi.loadData(key, null);
                  if (raw === null || raw === '') return (fallback === undefined ? null : fallback);
                  try { return JSON.parse(raw); } catch(_) { return (fallback === undefined ? null : fallback); }
                },
                removeData: function(key) {
                  try { var nb = b(); if (nb && nb.removeData) nb.removeData(String(key)); } catch(_) {}
                  try { window.localStorage.removeItem(String(key)); } catch(_) {}
                },
                listKeys: function() {
                  try {
                    var nb = b();
                    if (nb && nb.listKeys) return JSON.parse(nb.listKeys() || '[]');
                  } catch(_) {}
                  return [];
                },
                getViewport: function() {
                  try {
                    var nb = b();
                    if (nb && nb.getViewport) {
                      var parsed = JSON.parse(nb.getViewport());
                      if (parsed && parsed.width > 0) {
                        window.__AIO_VIEWPORT__ = parsed;
                        return parsed;
                      }
                    }
                  } catch(_) {}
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
                  try { var nb = b(); if (nb && nb.toast) nb.toast(String(msg || '')); } catch(_) {}
                },
                share: function(title, text) {
                  try { var nb = b(); if (nb && nb.share) nb.share(String(title || ''), String(text || '')); } catch(_) {}
                },
                close: function() {
                  try { var nb = b(); if (nb && nb.close) nb.close(); } catch(_) {}
                }
              };
              window.AIO = aioApi;

              // Route navigator.vibrate cleanly through native Android Vibrator so WebView haptics always work
              try {
                if (typeof navigator !== 'undefined') {
                  var nativeVib = function(pattern) {
                    var nb = b();
                    if (!nb || !nb.haptic) return false;
                    if (typeof pattern === 'number') {
                      if (pattern <= 0) return true;
                      nb.haptic(String(Math.round(pattern)));
                      return true;
                    }
                    if (Array.isArray(pattern) && pattern.length > 0) {
                      var ms = Number(pattern[0]) || 18;
                      nb.haptic(String(Math.round(ms)));
                      return true;
                    }
                    nb.haptic('light');
                    return true;
                  };
                  Object.defineProperty(navigator, 'vibrate', { value: nativeVib, configurable: true });
                }
              } catch(_) {}

              window.addEventListener('error', function(e){
                try {
                  var nb = b();
                  if (nb && nb.reportError) {
                    nb.reportError((e.message || 'Script error') + ' (L' + (e.lineno || 0) + ')');
                  }
                } catch(_) {}
              });
              window.addEventListener('unhandledrejection', function(e){
                try {
                  var r = e.reason ? (e.reason.message || String(e.reason)) : 'Promise rejected';
                  var nb = b();
                  if (nb && nb.reportError) nb.reportError(r);
                } catch(_) {}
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
