package com.example.gemini.android

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.AioContainer
import com.example.data.local.GeminiConnectionMode
import com.example.gemini.protocol.AccountRef
import com.example.gemini.protocol.BootstrapParseResult
import com.example.gemini.protocol.GeminiErrorCode
import com.example.gemini.protocol.GeminiProtocolConstants
import com.example.ui.theme.AioMobileTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.net.URI
import java.net.URLDecoder

/**
 * Pure-JVM navigation & cookie-completion policy for [GeminiWebSignInActivity].
 * Allows Google auth country domains, 2-step / device verification hops, and
 * `intent://` fallback URLs while preventing unrelated off-site navigations.
 */
object GeminiWebAuthUrlPolicy {
    private val GOOGLE_CC_TLD_ACCOUNTS = Regex("""^(accounts|myaccount|consent)\.google\.[a-z]{2,3}(\.[a-z]{2})?$""")
    private val GOOGLE_CC_TLD_ROOT = Regex("""^(www\.)?google\.[a-z]{2,3}(\.[a-z]{2})?$""")
    private val ALLOWED_EXACT_OR_SUFFIX = listOf(
        "gemini.google.com",
        "accounts.google.com",
        "accounts.youtube.com",
        "myaccount.google.com",
        "consent.google.com",
        "consent.youtube.com",
        "ogs.google.com",
        "apis.google.com",
        "play.google.com",
        "support.google.com",
        "www.google.com",
        "google.com",
        "gstatic.com",
        "googleapis.com",
        "googleusercontent.com",
        "youtube.com",
        "g.co",
        "youtu.be"
    )

    fun isAllowedNavigation(url: String, isMainFrame: Boolean): Boolean {
        val raw = url.trim()
        if (raw.isEmpty()) return false
        if (raw.equals("about:blank", ignoreCase = true)) return true
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme !in setOf("http", "https")) return false
        if (!isMainFrame) return true
        val host = uri.host?.lowercase()?.trimEnd('.').orEmpty()
        if (host.isEmpty()) return false
        if (ALLOWED_EXACT_OR_SUFFIX.any { suffix -> host == suffix || host.endsWith(".$suffix") }) {
            return true
        }
        return GOOGLE_CC_TLD_ACCOUNTS.matches(host) || GOOGLE_CC_TLD_ROOT.matches(host)
    }

    fun extractAllowedFallbackUrl(intentUrl: String): String? {
        val raw = intentUrl.trim()
        if (!raw.startsWith("intent:", ignoreCase = true)) return null
        val match = Regex("""(?:^|[;#])S\.browser_fallback_url=([^;#]+)""").find(raw) ?: return null
        val decoded = runCatching {
            URLDecoder.decode(match.groupValues[1], Charsets.UTF_8.name())
        }.getOrNull() ?: return null
        return decoded.takeIf { isAllowedNavigation(it, isMainFrame = true) }
    }

    fun isOnGeminiHost(url: String): Boolean {
        val host = runCatching { URI(url.trim()).host?.lowercase() }.getOrNull().orEmpty()
        return host == "gemini.google.com" || host.endsWith(".gemini.google.com")
    }

    /**
     * True when authentication cookies already exist (`hasPsidCookie`) and Google's sign-in
     * flow appears to have stopped on a post-verification landing/CheckCookie page instead of
     * returning to `gemini.google.com/app`.
     */
    fun shouldNudgeToGeminiApp(currentUrl: String, hasPsidCookie: Boolean): Boolean {
        if (!hasPsidCookie) return false
        val raw = currentUrl.trim()
        if (raw.isEmpty() || isOnGeminiHost(raw)) return false
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        val host = uri.host?.lowercase().orEmpty()
        val fullLower = raw.lowercase()
        val isGoogleAuthOrAccountHost =
            host.startsWith("accounts.google.") ||
                host.startsWith("myaccount.google.") ||
                host == "accounts.youtube.com" ||
                host == "www.google.com" ||
                host == "google.com"
        if (!isGoogleAuthOrAccountHost) return false

        // Keep explicit user-choice and challenge screens (account chooser, consent, password, 2FA) uninterrupted
        val activeInteractiveHints = listOf(
            "accountchooser",
            "consent.google",
            "/signin/v2/identifier",
            "/v3/signin/identifier",
            "/v3/signin/confirmidentifier",
            "/signin/rejected",
            "/challenge/",
            "/passkey",
            "/addsession",
            "rotatecookies",
            "servicelogin"
        )
        if (activeInteractiveHints.any { fullLower.contains(it) }) return false

        val postAuthHints = listOf(
            "checkcookie",
            "setsid",
            "interactivelogin",
            "manageaccount",
            "myaccount.google"
        )
        return postAuthHints.any { fullLower.contains(it) } ||
            !fullLower.contains("/signin")
    }
}

/**
 * Isolated WebView sign-in capture for Gemini Web sessions (Spec §§5.1, 5.2, 17).
 * - Uses Chrome-like user agent without WebView (`wv`) marker.
 * - Exposes ZERO `addJavascriptInterface` bridges.
 * - Awaits clearing of global WebView CookieManager BEFORE loading Google sign-in AND after
 *   capture so accounts never bleed into each other.
 * - Supports atomic **in-place re-authentication** when [EXTRA_EXISTING_ACCOUNT_ID] is passed,
 *   preserving all existing 1:1 thread bindings.
 * - Collects cookies from Gemini/Google auth endpoints and verifies via real bootstrap request
 *   before committing to [WebSessionVault].
 */
class GeminiWebSignInActivity : ComponentActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val pollHandler = Handler(Looper.getMainLooper())
    private var webViewRef: WebView? = null
    private var captured = false
    private var accountIdArg: String? = null
    private var accountLabelArg: String = "Account 1"

    private var cookiesCleared by mutableStateOf(false)
    private var statusText by mutableStateOf("Preparing a clean Google sign-in window…")
    private var loadProgress by mutableIntStateOf(0)
    private var blockedOrErrored by mutableStateOf(false)
    private var verifying by mutableStateOf(false)
    private var hasSessionCookieReady by mutableStateOf(false)

    private var nudgeToGeminiCount = 0
    private var lastNudgeAtMs = 0L
    private var psidSeenTicksOffGemini = 0
    private var transientVerifyFailures = 0
    private var lastAutoVerifyCookieHash = 0
    private var lastAutoVerifyAtMs = 0L

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed || captured) return
            if (!verifying && cookiesCleared && !blockedOrErrored) {
                checkCookieJarAndCapture(webViewRef?.url.orEmpty())
            }
            // Keep polling gently until session capture succeeds or Activity finishes
            if (!captured && !isFinishing && !isDestroyed) {
                pollHandler.postDelayed(this, 1_400L)
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        accountIdArg = intent.getStringExtra(EXTRA_EXISTING_ACCOUNT_ID)?.takeIf { it.isNotBlank() }
        accountLabelArg = intent.getStringExtra(EXTRA_ACCOUNT_LABEL)?.takeIf { it.isNotBlank() } ?: "Account 1"
        val isReauth = accountIdArg != null

        // Await cookie wipe BEFORE loading WebView so prior accounts never bleed (Spec §5.2)
        scope.launch {
            WebSessionVault.clearAppWebViewCookiesAndAwait()
            cookiesCleared = true
            statusText = if (isReauth) {
                "Re-sign in to restore $accountLabelArg (keeps all linked threads)."
            } else {
                "Sign in on Google's page to connect Gemini."
            }
            pollHandler.postDelayed(pollRunnable, 1_400L)
        }

        setContent {
            BackHandler(enabled = true) {
                val wv = webViewRef
                if (wv != null && wv.canGoBack()) {
                    wv.goBack()
                } else {
                    finishWithFallback(FALLBACK_CANCELLED)
                }
            }

            AioMobileTheme {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text(if (isReauth) "Reconnect $accountLabelArg" else "Connect Gemini") },
                            navigationIcon = {
                                IconButton(
                                    onClick = { finishWithFallback(FALLBACK_CANCELLED) },
                                    modifier = Modifier.testTag("web_signin_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = "Back"
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = {
                                        blockedOrErrored = false
                                        webViewRef?.reload()
                                    },
                                    modifier = Modifier.testTag("web_signin_reload_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = "Reload page"
                                    )
                                }
                            }
                        )
                    }
                ) { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                    ) {
                        if (!cookiesCleared || loadProgress in 1..99 || verifying) {
                            LinearProgressIndicator(
                                progress = {
                                    if (!cookiesCleared || verifying) 1f else loadProgress / 100f
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Surface(
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Reads only AIO's own sign-in window (Chrome cannot share cookies here).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (hasSessionCookieReady && !verifying && !captured) {
                                    Spacer(Modifier.height(2.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                blockedOrErrored = false
                                                transientVerifyFailures = 0
                                                lastAutoVerifyCookieHash = 0
                                                checkCookieJarAndCapture(
                                                    currentUrl = webViewRef?.url.orEmpty(),
                                                    forceAttempt = true
                                                )
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("web_signin_finish_now_button")
                                        ) {
                                            Text("Finish Sign-In Now")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                blockedOrErrored = false
                                                nudgeToGeminiCount = 0
                                                transientVerifyFailures = 0
                                                statusText = "Opening Gemini…"
                                                webViewRef?.loadUrl(GeminiProtocolConstants.ENDPOINT_APP)
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("web_signin_open_gemini_button")
                                        ) {
                                            Text("Open Gemini")
                                        }
                                    }
                                }
                                if (blockedOrErrored) {
                                    Spacer(Modifier.height(4.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { finishWithFallback(FALLBACK_PASTE_HEADER) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("web_signin_paste_fallback")
                                        ) {
                                            Text("Paste cookie header")
                                        }
                                        OutlinedButton(
                                            onClick = { finishWithFallback(FALLBACK_MANUAL_FIELDS) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("web_signin_manual_fallback")
                                        ) {
                                            Text("Enter 2 fields")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                blockedOrErrored = false
                                                transientVerifyFailures = 0
                                                lastAutoVerifyCookieHash = 0
                                                statusText = "Retrying Gemini sign-in…"
                                                webViewRef?.loadUrl(GeminiProtocolConstants.ENDPOINT_APP)
                                            },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("web_signin_retry_button")
                                        ) {
                                            Text("Retry")
                                        }
                                    }
                                }
                            }
                        }

                        if (cookiesCleared) {
                            AndroidView(
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        webViewRef = this
                                        settings.apply {
                                            javaScriptEnabled = true
                                            domStorageEnabled = true
                                            databaseEnabled = true
                                            allowFileAccess = false
                                            allowContentAccess = false
                                            cacheMode = WebSettings.LOAD_DEFAULT
                                            userAgentString = GeminiProtocolConstants.CHROME_BROWSER_USER_AGENT
                                            javaScriptCanOpenWindowsAutomatically = true
                                            setSupportMultipleWindows(true)
                                        }
                                        val cm = CookieManager.getInstance()
                                        cm.setAcceptCookie(true)
                                        cm.setAcceptThirdPartyCookies(this, true)
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                                loadProgress = newProgress
                                            }

                                            override fun onCreateWindow(
                                                view: WebView?,
                                                isDialog: Boolean,
                                                isUserGesture: Boolean,
                                                resultMsg: Message?
                                            ): Boolean {
                                                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                                val mainView = webViewRef ?: return false
                                                transport.webView = mainView
                                                resultMsg.sendToTarget()
                                                return true
                                            }
                                        }
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?
                                            ): Boolean {
                                                val targetUrl = request?.url?.toString().orEmpty()
                                                if (targetUrl.startsWith("intent:", ignoreCase = true)) {
                                                    val fallback = GeminiWebAuthUrlPolicy.extractAllowedFallbackUrl(targetUrl)
                                                    if (fallback != null) {
                                                        view?.loadUrl(fallback)
                                                    }
                                                    return true
                                                }
                                                val isMain = request?.isForMainFrame ?: true
                                                return !GeminiWebAuthUrlPolicy.isAllowedNavigation(targetUrl, isMain)
                                            }

                                            override fun onPageStarted(
                                                view: WebView?,
                                                url: String?,
                                                favicon: android.graphics.Bitmap?
                                            ) {
                                                blockedOrErrored = false
                                                val u = url.orEmpty()
                                                if (GeminiWebAuthUrlPolicy.isOnGeminiHost(u) && !verifying) {
                                                    statusText = "Loading Gemini session…"
                                                }
                                            }

                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                val currentUrl = url.orEmpty()
                                                CookieManager.getInstance().flush()
                                                checkBlockedPage(view)
                                                checkCookieJarAndCapture(currentUrl)
                                            }

                                            override fun onReceivedError(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                                error: WebResourceError?
                                            ) {
                                                if (request?.isForMainFrame == true) {
                                                    blockedOrErrored = true
                                                    val desc = error?.description?.toString().orEmpty()
                                                    statusText = if (desc.isNotBlank()) {
                                                        "Page load interrupted ($desc). Tap Retry or Finish Sign-In Now."
                                                    } else {
                                                        "Page load interrupted. Tap Retry or use cookie fallback."
                                                    }
                                                }
                                            }

                                            override fun onRenderProcessGone(
                                                view: WebView?,
                                                detail: android.webkit.RenderProcessGoneDetail?
                                            ): Boolean {
                                                blockedOrErrored = true
                                                statusText = "Browser process restarted. Tap Retry to continue signing in."
                                                webViewRef = null
                                                runCatching { view?.destroy() }
                                                return true
                                            }
                                        }
                                        loadUrl(GeminiProtocolConstants.ENDPOINT_APP)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }

    private fun readCombinedCookies(): String {
        val cm = CookieManager.getInstance()
        runCatching { cm.flush() }
        val rootGoogle = cm.getCookie("https://google.com").orEmpty()
        val accountsCookies = cm.getCookie("https://accounts.google.com").orEmpty()
        val myAccountCookies = cm.getCookie("https://myaccount.google.com").orEmpty()
        val geminiCookies = cm.getCookie("https://gemini.google.com").orEmpty()
        return listOf(rootGoogle, accountsCookies, myAccountCookies, geminiCookies)
            .fold("") { acc, next ->
                WebSessionVault.mergeCookieHeaders(acc, next)
            }
    }

    private fun checkBlockedPage(view: WebView?) {
        val title = view?.title.orEmpty().lowercase()
        val url = view?.url.orEmpty().lowercase()
        if (title.contains("couldn't sign you in") ||
            title.contains("not secure") ||
            url.contains("rejected") ||
            url.contains("disallowed_useragent")
        ) {
            blockedOrErrored = true
            statusText = "Google blocked sign-in in this window. Use Paste cookie header or Enter 2 fields."
        }
    }

    private fun checkCookieJarAndCapture(currentUrl: String, forceAttempt: Boolean = false) {
        if (captured || verifying || isFinishing || isDestroyed) return

        val combinedHeader = readCombinedCookies()
        val psid = WebSessionVault.extractCookieValue(combinedHeader, "__Secure-1PSID")
        val hasPsid = psid.isNotBlank()
        hasSessionCookieReady = hasPsid
        if (!hasPsid) {
            psidSeenTicksOffGemini = 0
            return
        }

        val onGemini = GeminiWebAuthUrlPolicy.isOnGeminiHost(currentUrl)
        if (!onGemini && !forceAttempt) {
            psidSeenTicksOffGemini += 1
            if (psidSeenTicksOffGemini >= 2 &&
                GeminiWebAuthUrlPolicy.shouldNudgeToGeminiApp(currentUrl, hasPsidCookie = true)
            ) {
                val now = System.currentTimeMillis()
                if (nudgeToGeminiCount < 2 && now - lastNudgeAtMs >= 3_500L) {
                    nudgeToGeminiCount += 1
                    lastNudgeAtMs = now
                    statusText = "Device verified — finishing redirect to Gemini…"
                    webViewRef?.loadUrl(GeminiProtocolConstants.ENDPOINT_APP)
                } else {
                    statusText = "Google sign-in verified. Tap \"Finish Sign-In Now\" above if this page stays loading."
                }
            }
            if (psidSeenTicksOffGemini < 4) return
        }

        val combinedHash = (combinedHeader + "|" + currentUrl.substringBefore('?')).hashCode()
        val nowMs = System.currentTimeMillis()
        if (!forceAttempt && transientVerifyFailures > 0) {
            val cookieOrHostChanged = combinedHash != lastAutoVerifyCookieHash
            val cooldownMs = (transientVerifyFailures.coerceAtMost(4) * 3_500L)
            if (!cookieOrHostChanged && (nowMs - lastAutoVerifyAtMs < cooldownMs || transientVerifyFailures >= 3)) {
                return
            }
        }
        lastAutoVerifyCookieHash = combinedHash
        lastAutoVerifyAtMs = nowMs

        captured = true
        verifying = true
        statusText = "Verifying Gemini session…"

        scope.launch {
            val container = AioContainer.getInstance(applicationContext)
            val outcome = container.webSessionClient.verifyRawCookies(combinedHeader)
            when (val result = outcome.result) {
                is BootstrapParseResult.Success -> {
                    val saved = runCatching {
                        container.webSessionVault.saveAccountWithCookies(
                            existingId = accountIdArg,
                            label = accountLabelArg,
                            cookieHeader = outcome.mergedCookieHeader.ifBlank { combinedHeader },
                            initialModels = result.discoveredModels
                        )
                    }.getOrElse { err ->
                        captured = false
                        verifying = false
                        statusText = err.localizedMessage ?: "Secure Keystore unavailable — unable to store session."
                        return@launch
                    }
                    container.preferencesStore.setActiveWebAccountId(saved.id)
                    container.preferencesStore.setGeminiConnectionMode(GeminiConnectionMode.WEB_SESSION)
                    val acctRef = AccountRef(
                        id = saved.id,
                        label = saved.label,
                        mode = com.example.gemini.protocol.GeminiConnectionMode.WEB_SESSION
                    )
                    runCatching { container.webSessionClient.init(acctRef) }
                    runCatching { container.geminiAccountSyncCoordinator.refreshUsage(acctRef, container.webSessionClient) }
                    WebSessionVault.clearAppWebViewCookiesAndAwait()
                    val out = Intent().apply {
                        putExtra(RESULT_ACCOUNT_ID, saved.id)
                        putExtra(RESULT_STATUS, RESULT_OK_CONNECTED)
                    }
                    setResult(Activity.RESULT_OK, out)
                    finish()
                }
                is BootstrapParseResult.Failure -> {
                    captured = false
                    verifying = false
                    transientVerifyFailures += 1
                    if (result.code == GeminiErrorCode.AUTH_EXPIRED && transientVerifyFailures <= 2 && !forceAttempt) {
                        statusText = "Waiting for Google redirect to settle…"
                    } else {
                        blockedOrErrored = true
                        statusText = result.message.ifBlank {
                            "Sign-in verification failed. Try Finish Sign-In Now or paste cookies manually."
                        }
                    }
                }
            }
        }
    }

    private fun finishWithFallback(reason: String) {
        scope.launch {
            WebSessionVault.clearAppWebViewCookiesAndAwait()
            val out = Intent().putExtra(RESULT_STATUS, reason)
            setResult(Activity.RESULT_CANCELED, out)
            finish()
        }
    }

    override fun onDestroy() {
        pollHandler.removeCallbacks(pollRunnable)
        scope.cancel()
        webViewRef?.let { wv ->
            runCatching {
                wv.stopLoading()
                wv.destroy()
            }
        }
        webViewRef = null
        WebSessionVault.clearAppWebViewCookies()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_EXISTING_ACCOUNT_ID = "extra_existing_account_id"
        const val EXTRA_ACCOUNT_LABEL = "extra_account_label"
        const val RESULT_ACCOUNT_ID = "result_account_id"
        const val RESULT_STATUS = "result_status"
        const val RESULT_OK_CONNECTED = "connected"
        const val FALLBACK_PASTE_HEADER = "fallback_paste"
        const val FALLBACK_MANUAL_FIELDS = "fallback_manual"
        const val FALLBACK_CANCELLED = "cancelled"

        fun createIntent(
            context: Context,
            existingAccountId: String? = null,
            accountLabel: String = "Account 1"
        ): Intent = Intent(context, GeminiWebSignInActivity::class.java).apply {
            if (!existingAccountId.isNullOrBlank()) putExtra(EXTRA_EXISTING_ACCOUNT_ID, existingAccountId)
            putExtra(EXTRA_ACCOUNT_LABEL, accountLabel)
        }
    }
}
