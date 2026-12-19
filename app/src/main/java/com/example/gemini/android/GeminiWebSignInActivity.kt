package com.example.gemini.android

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import com.example.gemini.protocol.GeminiProtocolConstants
import com.example.ui.theme.AioMobileTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Isolated WebView sign-in capture for Gemini Web sessions (Spec §§5.1, 5.2, 17).
 * - Uses Chrome-like user agent without WebView (`wv`) marker.
 * - Exposes ZERO `addJavascriptInterface` bridges.
 * - Awaits clearing of global WebView CookieManager BEFORE loading Google sign-in AND after
 *   capture so accounts never bleed into each other.
 * - Supports atomic **in-place re-authentication** when [EXTRA_EXISTING_ACCOUNT_ID] is passed,
 *   preserving all existing 1:1 thread bindings.
 * - Collects cookies ONLY from `gemini.google.com` and `accounts.google.com`.
 * - Verifies cookies via a real bootstrap request before committing to [WebSessionVault].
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

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!captured && !verifying && !isFinishing) {
                checkCookieJarAndCapture(webViewRef?.url.orEmpty())
                pollHandler.postDelayed(this, 1_100L)
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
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
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back"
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
                                if (blockedOrErrored) {
                                    Spacer(Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { finishWithFallback(FALLBACK_PASTE_HEADER) },
                                            modifier = Modifier.testTag("web_signin_paste_fallback")
                                        ) {
                                            Text("Paste cookie header")
                                        }
                                        OutlinedButton(
                                            onClick = { finishWithFallback(FALLBACK_MANUAL_FIELDS) },
                                            modifier = Modifier.testTag("web_signin_manual_fallback")
                                        ) {
                                            Text("Enter 2 fields")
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
                                            setSupportMultipleWindows(false)
                                        }
                                        CookieManager.getInstance().setAcceptCookie(true)
                                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                                loadProgress = newProgress
                                            }
                                        }
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?
                                            ): Boolean {
                                                val host = request?.url?.host?.lowercase().orEmpty()
                                                val allowed = ALLOWED_HOST_SUFFIXES.any { suffix ->
                                                    host == suffix || host.endsWith(".$suffix")
                                                }
                                                return !allowed
                                            }

                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                val currentUrl = url.orEmpty()
                                                checkBlockedPage(view)
                                                checkCookieJarAndCapture(currentUrl)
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

    private fun checkCookieJarAndCapture(currentUrl: String) {
        if (captured || verifying || isFinishing) return
        val onGeminiApp = currentUrl.startsWith("https://gemini.google.com/app", ignoreCase = true) ||
            (currentUrl.startsWith("https://gemini.google.com/", ignoreCase = true) && !currentUrl.contains("accounts.google.com"))
        if (!onGeminiApp) return

        val cm = CookieManager.getInstance()
        val geminiCookies = cm.getCookie("https://gemini.google.com").orEmpty()
        val accountsCookies = cm.getCookie("https://accounts.google.com").orEmpty()
        val combinedHeader = WebSessionVault.mergeCookieHeaders(accountsCookies, geminiCookies)

        val psid = WebSessionVault.extractCookieValue(combinedHeader, "__Secure-1PSID")
        if (psid.isBlank()) return

        captured = true
        verifying = true
        statusText = "Verifying Gemini session…"

        scope.launch {
            val container = AioContainer.getInstance(applicationContext)
            val outcome = container.webSessionClient.verifyRawCookies(combinedHeader)
            when (val result = outcome.result) {
                is BootstrapParseResult.Success -> {
                    val saved = container.webSessionVault.saveAccountWithCookies(
                        existingId = accountIdArg,
                        label = accountLabelArg,
                        cookieHeader = outcome.mergedCookieHeader.ifBlank { combinedHeader },
                        initialModels = result.discoveredModels
                    )
                    container.preferencesStore.setActiveWebAccountId(saved.id)
                    container.preferencesStore.setGeminiConnectionMode(GeminiConnectionMode.WEB_SESSION)
                    // Warm the session and pull real usage immediately so the UI is 1:1 on return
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
                    blockedOrErrored = true
                    statusText = result.message.ifBlank {
                        "Sign-in verification failed. Try pasting cookies manually."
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

        private val ALLOWED_HOST_SUFFIXES = listOf(
            "gemini.google.com",
            "accounts.google.com",
            "accounts.youtube.com",
            "g.co"
        )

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
