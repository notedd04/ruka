package com.example

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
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
import com.example.engine.PendingCreationFixBus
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

class GameWindowActivity : ComponentActivity() {

    private var activeWebView: WebView? = null
    private var immersiveEnabled: Boolean = true
    private var currentTitle: String = "App"
    private var launchIntentState by mutableStateOf<Intent?>(null)
    private var lastLoadedKey: String? = null
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private class RuntimeErrorBridge(
        private val onError: (String) -> Unit
    ) {
        @JavascriptInterface
        fun reportError(message: String) {
            if (message.isNotBlank()) onError(message.take(360))
        }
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

                var isExpandedControl by remember { mutableStateOf(false) }
                var isImmersive by remember { mutableStateOf(true) }
                var isLoading by remember(loadKey) { mutableStateOf(true) }
                var loadError by remember(loadKey) { mutableStateOf<String?>(null) }
                var showConsoleDialog by remember { mutableStateOf(false) }
                var snapshotToast by remember { mutableStateOf<String?>(null) }
                var pillOffsetX by remember { mutableFloatStateOf(0f) }
                var pillOffsetY by remember { mutableFloatStateOf(0f) }
                val runtimeLogs = remember(loadKey) { mutableStateListOf<String>() }
                val runtimeErrors = remember(loadKey) { mutableStateListOf<String>() }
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

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF05070E))
                        .testTag("standalone_app_window")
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
                                    settings.allowFileAccess = true
                                    settings.allowContentAccess = true
                                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    @Suppress("DEPRECATION")
                                    settings.databaseEnabled = true

                                    // Sync JS viewport whenever immersive system bars toggle or device rotates
                                    addOnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                                        val newW = right - left
                                        val newH = bottom - top
                                        val oldW = oldRight - oldLeft
                                        val oldH = oldBottom - oldTop
                                        if (newW > 0 && newH > 0 && (newW != oldW || newH != oldH)) {
                                            (v as? WebView)?.evaluateJavascript(
                                                "(function(){try{window.dispatchEvent(new Event('resize'));}catch(_){}})();",
                                                null
                                            )
                                        }
                                    }

                                    addJavascriptInterface(
                                        RuntimeErrorBridge { msg ->
                                            runOnUiThread {
                                                if (runtimeErrors.size < 30 && msg !in runtimeErrors) {
                                                    runtimeErrors.add(msg)
                                                }
                                                if (runtimeLogs.size < 80) runtimeLogs.add("ERR: $msg")
                                            }
                                        },
                                        "__aioNativeBridge"
                                    )

                                    webChromeClient = object : WebChromeClient() {
                                        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                            val cm = consoleMessage ?: return super.onConsoleMessage(consoleMessage)
                                            val entry = "[${cm.messageLevel()}] ${cm.message()} (L${cm.lineNumber()})"
                                            runOnUiThread {
                                                if (runtimeLogs.size < 80) runtimeLogs.add(entry)
                                                if (cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                                    val shortMsg = "${cm.message()} (L${cm.lineNumber()})"
                                                    if (runtimeErrors.size < 30 && shortMsg !in runtimeErrors) {
                                                        runtimeErrors.add(shortMsg)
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
                                            // Kick responsive layouts after WebView attaches full bounds
                                            view?.evaluateJavascript(
                                                "(function(){try{window.dispatchEvent(new Event('resize'));}catch(_){}})();",
                                                null
                                            )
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
                    AnimatedVisibility(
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
                    AnimatedVisibility(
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

                    // Draggable, unobtrusive translucent AIO handle pill so the app owns the full screen
                    Box(
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(top = 10.dp, end = 10.dp)
                            .align(Alignment.TopEnd)
                            .offset { IntOffset(pillOffsetX.roundToInt(), pillOffsetY.roundToInt()) }
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    pillOffsetX += dragAmount.x
                                    pillOffsetY += dragAmount.y
                                }
                            }
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xB8090D18),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            shadowElevation = 6.dp
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp)
                            ) {
                                AnimatedVisibility(visible = isExpandedControl) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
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
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Refresh,
                                                contentDescription = "Reload app",
                                                tint = Color.White.copy(alpha = 0.9f),
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }

                                        if (thumbPath.isNotBlank()) {
                                            IconButton(
                                                onClick = {
                                                    isExpandedControl = false
                                                    activeWebView?.postDelayed({ captureThumbnail(forceToast = true) }, 160L)
                                                },
                                                modifier = Modifier.size(38.dp)
                                            ) {
                                                Icon(
                                                    Icons.Outlined.CameraAlt,
                                                    contentDescription = "Update card thumbnail",
                                                    tint = Color.White.copy(alpha = 0.9f),
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = {
                                                isImmersive = !isImmersive
                                                immersiveEnabled = isImmersive
                                                configureFullscreenWindow(hideSystemBars = isImmersive)
                                            },
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                if (isImmersive) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                                                contentDescription = if (isImmersive) "Show system bars" else "Immersive fullscreen",
                                                tint = Color.White.copy(alpha = 0.9f),
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = { showConsoleDialog = true },
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.BugReport,
                                                contentDescription = "Console logs",
                                                tint = if (runtimeErrors.isNotEmpty()) Color(0xFFF87171) else Color.White.copy(alpha = 0.86f),
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = {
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
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Share,
                                                contentDescription = "Share app source",
                                                tint = Color.White.copy(alpha = 0.9f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = { finish() },
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Close app",
                                                tint = Color(0xFFFCA5A5),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(2.dp))
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isExpandedControl) Color(0xFF38BDF8)
                                            else Color.White.copy(alpha = 0.14f)
                                        )
                                        .clickable { isExpandedControl = !isExpandedControl }
                                        .testTag("app_window_aio_pill"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "AIO",
                                        fontFamily = JetBrainsMonoFamily,
                                        color = if (isExpandedControl) Color(0xFF05070E) else Color.White.copy(alpha = 0.92f),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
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

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && immersiveEnabled) {
            configureFullscreenWindow(hideSystemBars = true)
        }
    }

    override fun onPause() {
        activeWebView?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        activeWebView?.onResume()
    }

    override fun onDestroy() {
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
        if (html.contains("__aioNativeBridge")) return html
        val bridgeScript = """
            <script>
            (function(){
              window.addEventListener('error', function(e){
                try {
                  if (window.__aioNativeBridge) {
                    window.__aioNativeBridge.reportError((e.message || 'Script error') + ' (L' + (e.lineno || 0) + ')');
                  }
                } catch(_) {}
              });
              window.addEventListener('unhandledrejection', function(e){
                try {
                  var r = e.reason ? (e.reason.message || String(e.reason)) : 'Promise rejected';
                  if (window.__aioNativeBridge) window.__aioNativeBridge.reportError(r);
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
