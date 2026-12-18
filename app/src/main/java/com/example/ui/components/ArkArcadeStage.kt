package com.example.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.AioAuthEventBus
import com.example.engine.AioSandboxVfs
import com.example.engine.ArkCategory
import com.example.engine.ArkEngineBuilder
import com.example.engine.ArkProject
import com.example.engine.ProjectWebViewLoader
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import kotlin.math.hypot

data class StageConsoleEntry(
    val level: String,
    val message: String,
    val line: Int
)

private val MAIN_HANDLER = Handler(Looper.getMainLooper())

/**
 * Hardened WebView stage for Ark Games, Open-World Sandboxes, Interactive Stories & Micro-Apps.
 * - Prevents parent LazyColumn from stealing touch/drag events inside interactive canvases.
 * - Loads against deterministic virtual HTTPS origin (`https://aio.ark.local/`) for `localStorage`.
 * - Uses `rememberUpdatedState` to avoid stale callback captures across recompositions.
 * - Handles `onRenderProcessGone` (GPU/OOM WebView crash) gracefully without crashing the Activity.
 * - Extracts live `__AIO_FPS__:` telemetry without polluting console logs.
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun ArkWebStageView(
    project: ArkProject,
    reloadNonce: Int,
    onConsoleLog: (StageConsoleEntry) -> Unit = {},
    onFpsUpdate: (Int) -> Unit = {},
    onWebViewReady: (WebView) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val latestOnConsoleLog by rememberUpdatedState(onConsoleLog)
    val latestOnFpsUpdate by rememberUpdatedState(onFpsUpdate)
    val latestOnWebViewReady by rememberUpdatedState(onWebViewReady)
    val lifecycleOwner = LocalLifecycleOwner.current
    var rendererCrashed by remember(project.id, reloadNonce) { mutableStateOf(false) }
    var internalRecoveryNonce by remember { mutableIntStateOf(0) }
    var stageBootError by remember(project.id, reloadNonce, internalRecoveryNonce) { mutableStateOf<String?>(null) }
    var hasLiveFrame by remember(project.id, reloadNonce, internalRecoveryNonce) { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = webViewRef ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> runCatching {
                    wv.onResume()
                    wv.resumeTimers()
                }
                Lifecycle.Event.ON_PAUSE -> runCatching {
                    wv.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        AioAuthEventBus.signOutEvents.collect {
            runCatching {
                wv.clearCache(true)
                wv.evaluateJavascript("window.dispatchEvent(new CustomEvent('aio_signed_out'));", null)
            }
        }
    }

    if (rendererCrashed) {
        Surface(
            color = Color(0xFF0D111A),
            modifier = modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Stage renderer recovered",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "The WebView GPU process stopped under heavy graphics load. Reload to continue safely.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        rendererCrashed = false
                        stageBootError = null
                        internalRecoveryNonce++
                    },
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reload Stage")
                }
            }
        }
        return
    }

    val stageContext = androidx.compose.ui.platform.LocalContext.current
    val stageProjectLoader = remember(stageContext) {
        ProjectWebViewLoader(stageContext.applicationContext, AioSandboxVfs(stageContext.applicationContext))
    }

    val effectiveKey = "${project.id}:${project.htmlContent.hashCode()}:$reloadNonce:$internalRecoveryNonce"

    fun loadHtmlWhenSized(wv: WebView, key: String, html: String) {
        wv.tag = key
        val performLoad = {
            if (wv.tag == key) {
                runCatching {
                    val vfs = AioSandboxVfs(stageContext.applicationContext)
                    val matchedSlug = vfs.findProjectSlugByIdOrSlug(project.id)
                    val manifest = matchedSlug?.let { slug ->
                        com.example.engine.VfsManifest.fromJson(
                            runCatching { java.io.File(vfs.workRoot, "$slug/${AioSandboxVfs.MANIFEST_FILENAME}").readText() }.getOrDefault("")
                        )
                    }
                    if (manifest != null) {
                        wv.loadUrl(manifest.projectOriginBaseUrl() + manifest.normalizedMainPath().trimStart('/'))
                    } else {
                        wv.loadDataWithBaseURL(
                            ArkEngineBuilder.ARK_ORIGIN_BASE_URL,
                            html,
                            "text/html",
                            "UTF-8",
                            null
                        )
                    }
                }
            }
        }
        if (wv.width > 0 && wv.height > 0) {
            performLoad()
        } else {
            wv.doOnLayout { performLoad() }
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                var lastReportedFps = -1
                var lastLayoutW = 0
                var lastLayoutH = 0
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(android.graphics.Color.parseColor("#0B0D12"))
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
                    }
                    isHorizontalScrollBarEnabled = false
                    isVerticalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    isFocusable = true
                    isFocusableInTouchMode = true
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    // Prevent Chromium from zooming out to a 980px desktop virtual viewport on boot
                    settings.loadWithOverviewMode = false
                    settings.setSupportZoom(false)
                    settings.builtInZoomControls = false
                    settings.displayZoomControls = false
                    settings.textZoom = 100
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        settings.offscreenPreRaster = true
                    }
                    addOnLayoutChangeListener { v, left, top, right, bottom, _, _, _, _ ->
                        val nw = right - left
                        val nh = bottom - top
                        if (nw > 0 && nh > 0 && (nw != lastLayoutW || nh != lastLayoutH)) {
                            lastLayoutW = nw
                            lastLayoutH = nh
                            (v as? WebView)?.evaluateJavascript(
                                "window.dispatchEvent(new Event('resize'));",
                                null
                            )
                        }
                    }
                    setOnTouchListener { v, event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN,
                            MotionEvent.ACTION_MOVE -> v.parent?.requestDisallowInterceptTouchEvent(true)
                            MotionEvent.ACTION_UP,
                            MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                        false
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val url = request?.url?.toString().orEmpty()
                            val uri = request?.url
                            return !(url.startsWith(ArkEngineBuilder.ARK_ORIGIN_BASE_URL) ||
                                ProjectWebViewLoader.resolveHostSlug(uri) != null ||
                                url.startsWith("data:") ||
                                url.startsWith("blob:") ||
                                url == "about:blank")
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): android.webkit.WebResourceResponse? {
                            val reqUri = request?.url
                            if (ProjectWebViewLoader.resolveHostSlug(reqUri) != null) {
                                val served = stageProjectLoader.interceptRequest(
                                    request = request,
                                    onDiagnosticError = { diag ->
                                        MAIN_HANDLER.post {
                                            latestOnConsoleLog(StageConsoleEntry("ERROR", diag, 0))
                                        }
                                    }
                                )
                                if (served != null) return served
                            }
                            val url = reqUri?.toString().orEmpty().lowercase()
                            val corsHeaders = mapOf(
                                "Access-Control-Allow-Origin" to "*",
                                "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
                                "Access-Control-Allow-Headers" to "*"
                            )
                            if (url.endsWith("/favicon.ico") || url.endsWith("favicon.png")) {
                                return android.webkit.WebResourceResponse(
                                    "image/x-icon",
                                    "UTF-8",
                                    200,
                                    "OK",
                                    corsHeaders,
                                    java.io.ByteArrayInputStream(ByteArray(0))
                                )
                            }
                            val bundledPath = reqUri?.let { com.example.GameWindowActivity.resolveBundledVendorAssetPath(it) }
                            if (bundledPath != null) {
                                val mime = ProjectWebViewLoader.mimeTypeForPath(bundledPath)
                                val stream = runCatching { ctx.assets.open(bundledPath) }.getOrNull()
                                if (stream != null) {
                                    return android.webkit.WebResourceResponse(
                                        mime,
                                        "UTF-8",
                                        200,
                                        "OK",
                                        corsHeaders,
                                        stream
                                    )
                                }
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.evaluateJavascript(
                                """
                                (function(){
                                  try {
                                    window.dispatchEvent(new Event('resize'));
                                    var hasCanvasOrSvg = document.querySelectorAll('canvas,svg').length > 0;
                                    var hasStyles = document.querySelectorAll('style,link[rel="stylesheet"]').length > 0 || (document.body && document.body.getAttribute('style'));
                                    var txtLen = (document.body && document.body.innerText) ? document.body.innerText.trim().length : 0;
                                    if (!hasCanvasOrSvg && !hasStyles && txtLen < 120) {
                                      return 'UNFINISHED';
                                    }
                                    return 'OK';
                                  } catch(e) { return 'OK'; }
                                })();
                                """.trimIndent()
                            ) { status ->
                                val clean = status?.trim('"', ' ')
                                if (clean == "UNFINISHED" && stageBootError == null) {
                                    MAIN_HANDLER.post {
                                        stageBootError = "This preview looks unfinished (unstyled placeholder text with no canvas or layout)."
                                        latestOnConsoleLog(StageConsoleEntry("ERROR", "This preview looks unfinished", 1))
                                    }
                                }
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            val url = request?.url?.toString().orEmpty().lowercase()
                            if (url.endsWith("/favicon.ico") || url.endsWith("favicon.png")) return
                            val desc = error?.description?.toString().orEmpty()
                            if (desc.isNotBlank()) {
                                MAIN_HANDLER.post {
                                    latestOnConsoleLog(StageConsoleEntry("ERROR", desc, 0))
                                }
                            }
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?
                        ): Boolean {
                            val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                detail?.didCrash() == true
                            } else true
                            MAIN_HANDLER.post {
                                latestOnConsoleLog(
                                    StageConsoleEntry(
                                        "ERROR",
                                        if (didCrash) "WebView GPU process crashed — safely isolated."
                                        else "WebView renderer reclaimed by system memory.",
                                        0
                                    )
                                )
                                rendererCrashed = true
                            }
                            runCatching { view?.destroy() }
                            return true
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                            if (consoleMessage != null) {
                                val rawMsg = consoleMessage.message().orEmpty()
                                if (rawMsg.startsWith("__AIO_FPS__:")) {
                                    val fps = rawMsg.removePrefix("__AIO_FPS__:").trim().toIntOrNull()
                                    if (fps != null) {
                                        val clamped = fps.coerceIn(0, 240)
                                        if (clamped != lastReportedFps) {
                                            lastReportedFps = clamped
                                            MAIN_HANDLER.post {
                                                hasLiveFrame = true
                                                latestOnFpsUpdate(clamped)
                                            }
                                        }
                                    }
                                    return true
                                }
                                val levelName = consoleMessage.messageLevel()?.name ?: "LOG"
                                val entry = StageConsoleEntry(
                                    level = levelName,
                                    message = rawMsg,
                                    line = consoleMessage.lineNumber()
                                )
                                MAIN_HANDLER.post {
                                    if (levelName == "ERROR" && stageBootError == null && !hasLiveFrame) {
                                        stageBootError = rawMsg.take(220)
                                    }
                                    latestOnConsoleLog(entry)
                                }
                            }
                            return true
                        }
                    }
                    onResume()
                    resumeTimers()
                    webViewRef = this
                    loadHtmlWhenSized(this, effectiveKey, project.htmlContent)
                    latestOnWebViewReady(this)
                }
            },
            update = { wv ->
                if (wv.tag != effectiveKey) {
                    stageBootError = null
                    hasLiveFrame = false
                    loadHtmlWhenSized(wv, effectiveKey, project.htmlContent)
                    latestOnWebViewReady(wv)
                }
            },
            onRelease = { wv ->
                if (webViewRef === wv) webViewRef = null
                runCatching {
                    wv.onPause()
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.destroy()
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        val errMsg = stageBootError
        if (errMsg != null && !hasLiveFrame) {
            Surface(
                color = Color(0xE6121622),
                border = BorderStroke(1.dp, Color(0xFFF87171).copy(alpha = 0.55f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Renderer script error",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color(0xFFFCA5A5)
                    )
                    Text(
                        text = errMsg,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp,
                        color = Color(0xFFE2E8F0),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { stageBootError = null }) {
                            Text("Dismiss")
                        }
                        Button(
                            onClick = {
                                stageBootError = null
                                internalRecoveryNonce++
                            },
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reload")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Fullscreen Arcade & Open-World Stage Modal with toggleable touch controllers:
 * - Analog Stick + Sandbox Cluster (360° stick + CAR/E, NITRO/Shift, DRIFT/Space, MAP/M)
 * - Classic 4-Way D-Pad + A/B
 * Plus live FPS telemetry, runtime console, and one-tap "Fix with AI" error forwarding.
 */
@Composable
fun FullscreenArcadeDialog(
    project: ArkProject,
    initialShowGamepad: Boolean = project.category == ArkCategory.GAME || project.category == ArkCategory.OPEN_WORLD,
    reloadNonce: Int,
    onReload: () -> Unit,
    onFixErrorsWithAi: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val tokens = LocalAioVisualTokens.current
    val haptic = LocalHapticFeedback.current
    var showGamepad by remember(project.id) { mutableStateOf(initialShowGamepad) }
    var useAnalogStick by remember(project.id) { mutableStateOf(project.category == ArkCategory.OPEN_WORLD) }
    var showConsole by remember { mutableStateOf(false) }
    var showTopHud by remember { mutableStateOf(true) }
    var liveFps by remember(project.id, reloadNonce) { mutableIntStateOf(0) }
    val consoleLogs = remember(project.id) { mutableStateListOf<StageConsoleEntry>() }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    fun dispatchKey(type: String, key: String, code: String, keyCode: Int) {
        val safeKey = key.replace("'", "\\'")
        val js = "window.__aioDispatchKey && window.__aioDispatchKey('$type','$safeKey','$code',$keyCode);"
        activeWebView?.post { activeWebView?.evaluateJavascript(js, null) }
    }

    fun dispatchStick(x: Float, y: Float) {
        val cx = x.coerceIn(-1f, 1f)
        val cy = y.coerceIn(-1f, 1f)
        val js = "window.__aioSetAnalogStick && window.__aioSetAnalogStick(${"%.3f".format(cx)},${"%.3f".format(cy)});"
        activeWebView?.post { activeWebView?.evaluateJavascript(js, null) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogView = androidx.compose.ui.platform.LocalView.current
        if (!dialogView.isInEditMode) {
            DisposableEffect(dialogView) {
                val dialogWindow = (dialogView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
                dialogWindow?.let { win ->
                    WindowCompat.setDecorFitsSystemWindows(win, false)
                    win.setLayout(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        win.attributes = win.attributes.apply {
                            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                            } else {
                                android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                            }
                        }
                    }
                    @Suppress("DEPRECATION")
                    win.statusBarColor = android.graphics.Color.TRANSPARENT
                    @Suppress("DEPRECATION")
                    win.navigationBarColor = android.graphics.Color.TRANSPARENT
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        win.isNavigationBarContrastEnforced = false
                        win.isStatusBarContrastEnforced = false
                    }
                    val ctrl = WindowCompat.getInsetsController(win, dialogView)
                    ctrl.isAppearanceLightStatusBars = false
                    ctrl.isAppearanceLightNavigationBars = false
                    ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    ctrl.hide(WindowInsetsCompat.Type.systemBars())
                }
                onDispose {
                    dialogWindow?.let { win ->
                        WindowCompat.getInsetsController(win, dialogView).show(WindowInsetsCompat.Type.systemBars())
                    }
                }
            }
        }
        Surface(
            color = Color(0xFF06080E),
            contentColor = Color.White,
            modifier = Modifier
                .fillMaxSize()
                .testTag("ark_fullscreen_arcade_dialog")
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isCompactPhone = maxHeight < 700.dp || maxWidth < 380.dp
                val stickSize = if (isCompactPhone) 96.dp else 122.dp
                val padKeySize = 48.dp
                val padCenterGap = if (isCompactPhone) 32.dp else 44.dp
                val actionScale = if (isCompactPhone) 0.88f else 1f

                // TRUE edge-to-edge full-screen game canvas across both small & large phones
                ArkWebStageView(
                    project = project,
                    reloadNonce = reloadNonce,
                    onConsoleLog = { entry ->
                        if (consoleLogs.size >= 80) consoleLogs.removeAt(0)
                        consoleLogs.add(entry)
                    },
                    onFpsUpdate = { liveFps = it },
                    onWebViewReady = { activeWebView = it },
                    modifier = Modifier.fillMaxSize()
                )

                // Floating collapsible Top Stage Bar & Console (never steals permanent vertical game space)
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.displayCutout)
                ) {
                    if (showTopHud) {
                        Surface(
                            color = Color(0xCC070A12),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.12f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = if (isCompactPhone) 8.dp else 12.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { showTopHud = false }
                                        .padding(vertical = 4.dp)
                                ) {
                                    Text(
                                        text = project.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontFamily = SpaceGroteskFamily,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = project.category.label.uppercase(),
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 9.5.sp,
                                            color = Color(0xFF94A3B8)
                                        )
                                        if (liveFps > 0) {
                                            Text(
                                                text = "$liveFps FPS",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 9.5.sp,
                                                color = if (liveFps >= 45) Color(0xFF34D399) else Color(0xFFFBBF24)
                                            )
                                        }
                                        Text(
                                            text = "· tap to hide",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 9.sp,
                                            color = Color.White.copy(alpha = 0.42f)
                                        )
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (showGamepad) {
                                        Surface(
                                            color = Color(0xFF151B28),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                            shape = RoundedCornerShape(999.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    dispatchStick(0f, 0f)
                                                    useAnalogStick = !useAnalogStick
                                                }
                                                .testTag("arcade_pad_mode_btn")
                                        ) {
                                            Text(
                                                text = if (useAnalogStick) "STICK" else "D-PAD",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = tokens.highlightRim,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                    val errorCount = consoleLogs.count { it.level == "ERROR" }
                                    IconButton(
                                        onClick = { showConsole = !showConsole },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("arcade_console_toggle_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.BugReport,
                                            contentDescription = "Toggle Arcade Console",
                                            tint = if (errorCount > 0) Color(0xFFFCA5A5) else Color.White.copy(alpha = 0.80f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            showGamepad = !showGamepad
                                            if (!showGamepad) dispatchStick(0f, 0f)
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("arcade_gamepad_toggle_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Gamepad,
                                            contentDescription = if (showGamepad) "Hide Touch Gamepad" else "Show Touch Gamepad",
                                            tint = if (showGamepad) tokens.highlightRim else Color.White.copy(alpha = 0.72f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            consoleLogs.clear()
                                            liveFps = 0
                                            onReload()
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("arcade_reload_btn")
                                    ) {
                                        Icon(Icons.Outlined.Refresh, "Reset Arcade Stage", tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                    IconButton(
                                        onClick = onDismiss,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("ark_fullscreen_close_btn")
                                    ) {
                                        Icon(Icons.Outlined.Close, "Exit Fullscreen Stage", tint = Color.White, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Surface(
                                onClick = { showTopHud = true },
                                color = Color(0x99070A12),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.testTag("arcade_show_hud_btn")
                            ) {
                                Text(
                                    text = if (liveFps > 0) "HUD · $liveFps" else "HUD",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = Color.White.copy(alpha = 0.88f),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                AnimatedVisibility(visible = showConsole) {
                    val errors = consoleLogs.filter { it.level == "ERROR" }
                    Surface(
                        color = Color(0xFF101521),
                        border = BorderStroke(
                            1.dp,
                            if (errors.isNotEmpty()) Color(0xFFF87171).copy(alpha = 0.45f)
                            else Color.White.copy(alpha = 0.14f)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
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
                                    text = "ARK CONSOLE (${consoleLogs.size})",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = if (errors.isNotEmpty()) Color(0xFFFCA5A5) else tokens.highlightRim
                                )
                                Row {
                                    if (errors.isNotEmpty() && onFixErrorsWithAi != null) {
                                        TextButton(
                                            onClick = {
                                                val summary = errors.takeLast(6).joinToString("\n") {
                                                    "[L${it.line}] ${it.message}"
                                                }
                                                onDismiss()
                                                onFixErrorsWithAi(summary)
                                            }
                                        ) {
                                            Icon(Icons.Outlined.AutoFixHigh, null, Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Fix with AI")
                                        }
                                    }
                                    TextButton(onClick = { consoleLogs.clear() }) { Text("Clear") }
                                }
                            }
                            if (consoleLogs.isEmpty()) {
                                Text(
                                    text = "No console errors or logs.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.65f)
                                )
                            } else {
                                consoleLogs.takeLast(6).forEach { entry ->
                                    Text(
                                        text = "[${entry.level} L${entry.line}] ${entry.message}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        color = if (entry.level == "ERROR") Color(0xFFFCA5A5) else Color(0xFFCBD5E1)
                                    )
                                }
                            }
                        }
                    }
                }

                }

                // Translucent adaptive floating Handheld Controller so canvas fills 100% of small & large screens
                androidx.compose.animation.AnimatedVisibility(
                    visible = showGamepad,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0x66070A12))
                            .padding(
                                horizontal = if (isCompactPhone) 12.dp else 22.dp,
                                vertical = if (isCompactPhone) 8.dp else 14.dp
                            )
                            .testTag("arcade_touch_controller")
                    ) {
                        if (useAnalogStick) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AnalogThumbstick(
                                    accent = tokens.highlightRim,
                                    outerDp = stickSize,
                                    onMove = { x, y -> dispatchStick(x, y) },
                                    modifier = Modifier.testTag("arcade_analog_stick")
                                )

                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(if (isCompactPhone) 6.dp else 10.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ArcadeActionRoundButton(
                                            label = "M",
                                            subtitle = "MAP",
                                            sizeDp = (48 * actionScale).toInt().coerceAtLeast(48),
                                            accent = Color(0xFF94A3B8),
                                            onPressChange = { down ->
                                                dispatchKey(if (down) "keydown" else "keyup", "m", "KeyM", 77)
                                            },
                                            modifier = Modifier.testTag("arcade_btn_map")
                                        )
                                        ArcadeActionRoundButton(
                                            label = "E",
                                            subtitle = "CAR",
                                            sizeDp = (48 * actionScale).toInt().coerceAtLeast(48),
                                            accent = Color(0xFFFACC15),
                                            onPressChange = { down ->
                                                dispatchKey(if (down) "keydown" else "keyup", "e", "KeyE", 69)
                                            },
                                            modifier = Modifier.testTag("arcade_btn_interact")
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        ArcadeActionRoundButton(
                                            label = "",
                                            icon = Icons.Outlined.Bolt,
                                            subtitle = "NITRO",
                                            sizeDp = (52 * actionScale).toInt().coerceAtLeast(48),
                                            accent = Color(0xFF38BDF8),
                                            onPressChange = { down ->
                                                dispatchKey(if (down) "keydown" else "keyup", "Shift", "ShiftLeft", 16)
                                            },
                                            modifier = Modifier.testTag("arcade_btn_sprint")
                                        )
                                        ArcadeActionRoundButton(
                                            label = "B",
                                            subtitle = "DRIFT",
                                            sizeDp = (54 * actionScale).toInt().coerceAtLeast(48),
                                            accent = tokens.glowPrimary,
                                            onPressChange = { down ->
                                                dispatchKey(if (down) "keydown" else "keyup", " ", "Space", 32)
                                            },
                                            modifier = Modifier.testTag("arcade_btn_a")
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    ArcadePadKeyButton(
                                        icon = Icons.Outlined.KeyboardArrowUp,
                                        contentDescription = "D-Pad Up",
                                        accent = tokens.highlightRim,
                                        sizeDp = padKeySize,
                                        onPressChange = { down ->
                                            dispatchKey(if (down) "keydown" else "keyup", "ArrowUp", "ArrowUp", 38)
                                        },
                                        modifier = Modifier.testTag("arcade_dpad_up")
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(padCenterGap),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ArcadePadKeyButton(
                                            icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                            contentDescription = "D-Pad Left",
                                            accent = tokens.highlightRim,
                                            sizeDp = padKeySize,
                                            onPressChange = { down ->
                                                dispatchKey(if (down) "keydown" else "keyup", "ArrowLeft", "ArrowLeft", 37)
                                            },
                                            modifier = Modifier.testTag("arcade_dpad_left")
                                        )
                                        ArcadePadKeyButton(
                                            icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                            contentDescription = "D-Pad Right",
                                            accent = tokens.highlightRim,
                                            sizeDp = padKeySize,
                                            onPressChange = { down ->
                                                dispatchKey(if (down) "keydown" else "keyup", "ArrowRight", "ArrowRight", 39)
                                            },
                                            modifier = Modifier.testTag("arcade_dpad_right")
                                        )
                                    }
                                    ArcadePadKeyButton(
                                        icon = Icons.Outlined.KeyboardArrowDown,
                                        contentDescription = "D-Pad Down",
                                        accent = tokens.highlightRim,
                                        sizeDp = padKeySize,
                                        onPressChange = { down ->
                                            dispatchKey(if (down) "keydown" else "keyup", "ArrowDown", "ArrowDown", 40)
                                        },
                                        modifier = Modifier.testTag("arcade_dpad_down")
                                    )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(if (isCompactPhone) 12.dp else 16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ArcadeActionRoundButton(
                                        label = "B",
                                        subtitle = "PAUSE",
                                        sizeDp = (54 * actionScale).toInt().coerceAtLeast(46),
                                        accent = tokens.glowSecondary,
                                        onPressChange = { down ->
                                            dispatchKey(if (down) "keydown" else "keyup", "Enter", "Enter", 13)
                                        },
                                        modifier = Modifier.testTag("arcade_btn_b")
                                    )
                                    ArcadeActionRoundButton(
                                        label = "A",
                                        subtitle = "ACT",
                                        sizeDp = (56 * actionScale).toInt().coerceAtLeast(48),
                                        accent = tokens.glowPrimary,
                                        onPressChange = { down ->
                                            dispatchKey(if (down) "keydown" else "keyup", " ", "Space", 32)
                                        },
                                        modifier = Modifier.testTag("arcade_btn_a")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalogThumbstick(
    accent: Color,
    outerDp: Dp = 122.dp,
    onMove: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnMove by rememberUpdatedState(onMove)
    val maxRadiusPx = with(LocalDensity.current) { (outerDp * 0.33f).toPx() }
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var active by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(outerDp)
            .clip(CircleShape)
            .pointerInput(maxRadiusPx) {
                detectDragGestures(
                    onDragStart = { start ->
                        active = true
                        val center = Offset(size.width * 0.5f, size.height * 0.5f)
                        val delta = start - center
                        val dist = hypot(delta.x, delta.y).coerceAtLeast(1f)
                        val clamped = if (dist > maxRadiusPx) delta * (maxRadiusPx / dist) else delta
                        knobOffset = clamped
                        latestOnMove(clamped.x / maxRadiusPx, clamped.y / maxRadiusPx)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val next = knobOffset + dragAmount
                        val dist = hypot(next.x, next.y).coerceAtLeast(1f)
                        val clamped = if (dist > maxRadiusPx) next * (maxRadiusPx / dist) else next
                        knobOffset = clamped
                        latestOnMove(clamped.x / maxRadiusPx, clamped.y / maxRadiusPx)
                    },
                    onDragEnd = {
                        active = false
                        knobOffset = Offset.Zero
                        latestOnMove(0f, 0f)
                    },
                    onDragCancel = {
                        active = false
                        knobOffset = Offset.Zero
                        latestOnMove(0f, 0f)
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val baseR = size.minDimension * 0.46f
            drawCircle(
                color = Color(0xFF151B28),
                radius = baseR,
                center = center
            )
            drawCircle(
                color = if (active) accent.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.14f),
                radius = baseR,
                center = center,
                style = Stroke(width = 3f)
            )
            val kc = center + knobOffset
            drawCircle(
                color = if (active) accent.copy(alpha = 0.45f) else Color(0xFF283247),
                radius = size.minDimension * 0.21f,
                center = kc
            )
            drawCircle(
                color = if (active) accent else Color.White.copy(alpha = 0.45f),
                radius = size.minDimension * 0.21f,
                center = kc,
                style = Stroke(width = 3f)
            )
        }
    }
}

@Composable
private fun ArcadePadKeyButton(
    icon: ImageVector,
    contentDescription: String,
    accent: Color,
    sizeDp: Dp = 48.dp,
    onPressChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val latestOnPress by rememberUpdatedState(onPressChange)
    var pressed by remember { mutableStateOf(false) }

    Surface(
        color = if (pressed) accent.copy(alpha = 0.38f) else Color(0xB8151B28),
        border = BorderStroke(1.dp, if (pressed) accent else Color.White.copy(alpha = 0.18f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestOnPress(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            latestOnPress(false)
                        }
                    }
                )
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun ArcadeActionRoundButton(
    label: String,
    subtitle: String,
    accent: Color,
    sizeDp: Int = 56,
    icon: ImageVector? = null,
    onPressChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val latestOnPress by rememberUpdatedState(onPressChange)
    var pressed by remember { mutableStateOf(false) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
    ) {
        Surface(
            color = if (pressed) accent.copy(alpha = 0.48f) else accent.copy(alpha = 0.20f),
            border = BorderStroke(1.4.dp, accent.copy(alpha = if (pressed) 1f else 0.72f)),
            shape = CircleShape,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnPress(true)
                            try {
                                tryAwaitRelease()
                            } finally {
                                pressed = false
                                latestOnPress(false)
                            }
                        }
                    )
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = subtitle,
                        tint = Color.White,
                        modifier = Modifier.size(if (sizeDp < 50) 20.dp else 23.dp)
                    )
                } else {
                    Text(
                        text = label,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (sizeDp < 50) 15.sp else 18.sp,
                        color = Color.White
                    )
                }
            }
        }
        Text(
            text = subtitle,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.sp,
            color = Color.White.copy(alpha = 0.65f)
        )
    }
}
