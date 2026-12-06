package com.example.ui.components

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.ArkCategory
import com.example.engine.ArkEngineBuilder
import com.example.engine.ArkProject
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily

data class StageConsoleEntry(
    val level: String,
    val message: String,
    val line: Int
)

/**
 * Shared hardened WebView stage for Ark Games, Interactive Stories & Micro-Apps.
 * - Prevents parent LazyColumn from stealing touch/drag events inside interactive canvases.
 * - Loads against deterministic virtual HTTPS origin (`https://aio.ark.local/`) so `localStorage` works cleanly.
 * - Captures JS console & runtime errors safely without crashing.
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun ArkWebStageView(
    project: ArkProject,
    reloadNonce: Int,
    onConsoleLog: (StageConsoleEntry) -> Unit = {},
    onWebViewReady: (WebView) -> Unit = {},
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.parseColor("#0A0E16"))
                isFocusable = true
                isFocusableInTouchMode = true
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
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
                        return !(url.startsWith(ArkEngineBuilder.ARK_ORIGIN_BASE_URL) ||
                            url.startsWith("data:") ||
                            url == "about:blank")
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        val desc = error?.description?.toString().orEmpty()
                        if (desc.isNotBlank()) {
                            onConsoleLog(StageConsoleEntry("ERROR", desc, 0))
                        }
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                        if (consoleMessage != null) {
                            onConsoleLog(
                                StageConsoleEntry(
                                    level = consoleMessage.messageLevel()?.name ?: "LOG",
                                    message = consoleMessage.message().orEmpty(),
                                    line = consoleMessage.lineNumber()
                                )
                            )
                        }
                        return true
                    }
                }
                tag = "${project.id}:$reloadNonce"
                loadDataWithBaseURL(
                    ArkEngineBuilder.ARK_ORIGIN_BASE_URL,
                    project.htmlContent,
                    "text/html",
                    "UTF-8",
                    null
                )
                onWebViewReady(this)
            }
        },
        update = { wv ->
            onWebViewReady(wv)
            val key = "${project.id}:$reloadNonce"
            if (wv.tag != key) {
                wv.tag = key
                wv.loadDataWithBaseURL(
                    ArkEngineBuilder.ARK_ORIGIN_BASE_URL,
                    project.htmlContent,
                    "text/html",
                    "UTF-8",
                    null
                )
            }
        },
        onRelease = { wv ->
            wv.stopLoading()
            wv.loadUrl("about:blank")
            wv.destroy()
        },
        modifier = modifier
    )
}

/**
 * Fullscreen Arcade Stage Modal with toggleable Touch D-Pad + A/B controller
 * dispatching real KeyboardEvent down/up pairs into the embedded WebView.
 */
@Composable
fun FullscreenArcadeDialog(
    project: ArkProject,
    initialShowGamepad: Boolean = project.category == ArkCategory.GAME,
    reloadNonce: Int,
    onReload: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalAioVisualTokens.current
    val haptic = LocalHapticFeedback.current
    var showGamepad by remember(project.id) { mutableStateOf(initialShowGamepad) }
    var showConsole by remember { mutableStateOf(false) }
    val consoleLogs = remember { mutableStateListOf<StageConsoleEntry>() }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    fun dispatchKey(type: String, key: String, code: String, keyCode: Int) {
        val safeKey = key.replace("'", "\\'")
        val js = "window.__aioDispatchKey && window.__aioDispatchKey('$type','$safeKey','$code',$keyCode);"
        activeWebView?.post { activeWebView?.evaluateJavascript(js, null) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            color = Color(0xFF060911),
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding()
                .testTag("ark_fullscreen_arcade_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Arcade HUD
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = project.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = SpaceGroteskFamily,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${project.category.label.uppercase()} · ARCADE STAGE",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = tokens.highlightRim
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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
                                tint = if (errorCount > 0) Color(0xFFFCA5A5) else Color.White.copy(alpha = 0.78f)
                            )
                        }
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showGamepad = !showGamepad
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("arcade_gamepad_toggle_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Gamepad,
                                contentDescription = if (showGamepad) "Hide Touch Gamepad" else "Show Touch Gamepad",
                                tint = if (showGamepad) tokens.highlightRim else Color.White.copy(alpha = 0.72f)
                            )
                        }
                        IconButton(
                            onClick = {
                                consoleLogs.clear()
                                onReload()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("arcade_reload_btn")
                        ) {
                            Icon(Icons.Outlined.Refresh, "Reset Arcade Stage", tint = Color.White)
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("ark_fullscreen_close_btn")
                        ) {
                            Icon(Icons.Outlined.Close, "Exit Fullscreen Stage", tint = Color.White)
                        }
                    }
                }

                AnimatedVisibility(visible = showConsole) {
                    Surface(
                        color = Color(0xFF101624),
                        border = BorderStroke(1.dp, tokens.glowPrimary.copy(alpha = 0.32f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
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
                                    color = tokens.highlightRim
                                )
                                TextButton(onClick = { consoleLogs.clear() }) { Text("Clear") }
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

                // Embedded Game Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                        .clip(RoundedCornerShape(18.dp))
                ) {
                    ArkWebStageView(
                        project = project,
                        reloadNonce = reloadNonce,
                        onConsoleLog = { entry ->
                            if (consoleLogs.size >= 80) consoleLogs.removeAt(0)
                            consoleLogs.add(entry)
                        },
                        onWebViewReady = { activeWebView = it },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Ergonomic Handheld Touch D-Pad + A/B Controls
                AnimatedVisibility(
                    visible = showGamepad,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Surface(
                        color = Color(0xFF0E1422),
                        border = BorderStroke(1.dp, tokens.glowPrimary.copy(alpha = 0.28f)),
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("arcade_touch_controller")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 4-Way Touch D-Pad
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ArcadePadKeyButton(
                                    icon = Icons.Outlined.KeyboardArrowUp,
                                    contentDescription = "D-Pad Up",
                                    accent = tokens.highlightRim,
                                    onPressChange = { down ->
                                        dispatchKey(if (down) "keydown" else "keyup", "ArrowUp", "ArrowUp", 38)
                                    },
                                    modifier = Modifier.testTag("arcade_dpad_up")
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(44.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ArcadePadKeyButton(
                                        icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                        contentDescription = "D-Pad Left",
                                        accent = tokens.highlightRim,
                                        onPressChange = { down ->
                                            dispatchKey(if (down) "keydown" else "keyup", "ArrowLeft", "ArrowLeft", 37)
                                        },
                                        modifier = Modifier.testTag("arcade_dpad_left")
                                    )
                                    ArcadePadKeyButton(
                                        icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                        contentDescription = "D-Pad Right",
                                        accent = tokens.highlightRim,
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
                                    onPressChange = { down ->
                                        dispatchKey(if (down) "keydown" else "keyup", "ArrowDown", "ArrowDown", 40)
                                    },
                                    modifier = Modifier.testTag("arcade_dpad_down")
                                )
                            }

                            // Dual Action A / B Buttons
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ArcadeActionRoundButton(
                                    label = "B",
                                    subtitle = "PAUSE",
                                    accent = tokens.glowSecondary,
                                    onPressChange = { down ->
                                        dispatchKey(if (down) "keydown" else "keyup", "Enter", "Enter", 13)
                                    },
                                    modifier = Modifier.testTag("arcade_btn_b")
                                )
                                ArcadeActionRoundButton(
                                    label = "A",
                                    subtitle = "ACT",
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

@Composable
private fun ArcadePadKeyButton(
    icon: ImageVector,
    contentDescription: String,
    accent: Color,
    onPressChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }

    Surface(
        color = if (pressed) accent.copy(alpha = 0.34f) else Color(0xFF172033),
        border = BorderStroke(1.2.dp, if (pressed) accent else Color.White.copy(alpha = 0.16f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPressChange(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            onPressChange(false)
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
    onPressChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
    ) {
        Surface(
            color = if (pressed) accent.copy(alpha = 0.50f) else accent.copy(alpha = 0.22f),
            border = BorderStroke(1.6.dp, accent),
            shape = CircleShape,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPressChange(true)
                            try {
                                tryAwaitRelease()
                            } finally {
                                pressed = false
                                onPressChange(false)
                            }
                        }
                    )
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = label,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = Color.White
                )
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
