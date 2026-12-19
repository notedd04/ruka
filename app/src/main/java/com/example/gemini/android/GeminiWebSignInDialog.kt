package com.example.gemini.android

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.gemini.protocol.GeminiAccountState
import com.example.gemini.protocol.GeminiWebProtocol
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Isolated 3-method sign-in flow for Gemini Web Session (Spec v2 Sections 5.1, 5.2, 17):
 * 1. Connect with Google (WebView): Chrome UA without "; wv", ZERO JS interface, strictly Google/Gemini hosts,
 *    clears WebView cookies before and after capture so accounts never bleed into each other.
 * 2. Paste full cookie header.
 * 3. Two-field manual entry (__Secure-1PSID and optional __Secure-1PSIDTS), masked with show/hide.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiWebSignInDialog(
    vault: GeminiWebAccountVault,
    client: GeminiWebClient,
    defaultLabel: String,
    onConnected: (GeminiWebAccountSummary) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var methodIndex by remember { mutableIntStateOf(0) } // 0 = WebView, 1 = Header, 2 = Manual
    var accountLabel by remember { mutableStateOf(defaultLabel) }
    var rawCookieHeader by remember { mutableStateOf("") }
    var psid by remember { mutableStateOf("") }
    var psidts by remember { mutableStateOf("") }
    var revealTokens by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf("") }
    var isValidating by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var webViewCaptured by remember { mutableStateOf(false) }

    fun clearWebViewCookies(onDone: () -> Unit = {}) {
        val cm = CookieManager.getInstance()
        cm.removeAllCookies {
            cm.flush()
            onDone()
        }
    }

    fun validateAndSave(cookies: Map<String, String>) {
        if (isValidating) return
        if (!GeminiWebProtocol.hasMinimumAuthCookie(cookies)) {
            errorText = "Missing __Secure-1PSID cookie. Please sign in or paste the full cookie."
            return
        }
        isValidating = true
        errorText = ""
        statusText = "Testing session with Gemini…"
        scope.launch {
            val saved = vault.upsertAccount(
                label = accountLabel.ifBlank { defaultLabel },
                cookies = cookies,
                state = GeminiAccountState.ACTIVE
            )
            val boot = client.bootstrapAccount(saved.id, forceRefresh = true)
            isValidating = false
            boot.fold(
                onSuccess = {
                    clearWebViewCookies()
                    onConnected(saved)
                },
                onFailure = { ex ->
                    vault.removeAccount(saved.id)
                    errorText = ex.message ?: "Could not verify this session with Gemini."
                    statusText = ""
                }
            )
        }
    }

    // Clear global WebView cookie store BEFORE starting a new account sign-in
    LaunchedEffect(methodIndex) {
        if (methodIndex == 0 && !webViewCaptured) {
            clearWebViewCookies()
        }
    }

    // Poll CookieManager after redirect lands on gemini.google.com/app
    LaunchedEffect(methodIndex, webViewRef, webViewCaptured) {
        if (methodIndex != 0 || webViewCaptured) return@LaunchedEffect
        val cm = CookieManager.getInstance()
        while (!webViewCaptured && !isValidating) {
            delay(1_200L)
            val currentUrl = webViewRef?.url.orEmpty()
            if (currentUrl.startsWith("https://gemini.google.com/app")) {
                val cookieStr = cm.getCookie("https://gemini.google.com").orEmpty()
                val parsed = GeminiWebProtocol.parseCookieHeader(cookieStr)
                if (GeminiWebProtocol.hasMinimumAuthCookie(parsed)) {
                    webViewCaptured = true
                    validateAndSave(parsed)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
            clearWebViewCookies()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text("Connect Gemini", style = MaterialTheme.typography.titleMedium) },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("gemini_signin_close")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = accountLabel,
                        onValueChange = { accountLabel = it },
                        label = { Text("Account label") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_account_label_input")
                    )

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        listOf("Google page", "Header", "Manual").forEachIndexed { idx, label ->
                            SegmentedButton(
                                selected = methodIndex == idx,
                                onClick = {
                                    methodIndex = idx
                                    errorText = ""
                                    statusText = ""
                                },
                                shape = SegmentedButtonDefaults.itemShape(idx, 3),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }

                    Text(
                        text = when (methodIndex) {
                            0 -> "Signs in on Google's page inside AIO's isolated WebView (cannot read Chrome storage)."
                            1 -> "Paste a Cookie header copied from a signed-in gemini.google.com tab."
                            else -> "Enter __Secure-1PSID and optional __Secure-1PSIDTS. Stored encrypted with Android Keystore."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (errorText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.10f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    if (isValidating || statusText.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isValidating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                            Text(
                                text = statusText.ifBlank { "Verifying…" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                when (methodIndex) {
                    0 -> {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        @SuppressLint("SetJavaScriptEnabled")
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        settings.userAgentString = GeminiWebClient.CHROME_USER_AGENT
                                        settings.allowFileAccess = false
                                        settings.allowContentAccess = false
                                        // SECURITY: Zero JavaScript interface exposed to sign-in pages (Spec v2 Section 17).
                                        CookieManager.getInstance().setAcceptCookie(true)
                                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?
                                            ): Boolean {
                                                val host = request?.url?.host?.lowercase().orEmpty()
                                                val allowed = host == "gemini.google.com" ||
                                                    host.endsWith(".google.com") ||
                                                    host.endsWith(".googleusercontent.com") ||
                                                    host.endsWith(".gstatic.com")
                                                return !allowed
                                            }
                                        }
                                        loadUrl(GeminiWebProtocol.URL_APP)
                                        webViewRef = this
                                    }
                                }
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { methodIndex = 1 },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Use header instead")
                            }
                            Button(
                                enabled = !isValidating,
                                onClick = {
                                    val cookieStr = CookieManager.getInstance()
                                        .getCookie("https://gemini.google.com")
                                        .orEmpty()
                                    validateAndSave(GeminiWebProtocol.parseCookieHeader(cookieStr))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("gemini_capture_cookie_button")
                            ) {
                                Text("I'm signed in")
                            }
                        }
                    }

                    1 -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = rawCookieHeader,
                                onValueChange = { rawCookieHeader = it },
                                label = { Text("Full cookie header") },
                                placeholder = { Text("__Secure-1PSID=...; __Secure-1PSIDTS=...") },
                                minLines = 4,
                                maxLines = 8,
                                visualTransformation = if (revealTokens) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { revealTokens = !revealTokens }) {
                                        Icon(
                                            if (revealTokens) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (revealTokens) "Hide cookie" else "Show cookie"
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gemini_header_input")
                            )
                            Button(
                                enabled = !isValidating && rawCookieHeader.isNotBlank(),
                                onClick = {
                                    validateAndSave(GeminiWebProtocol.parseCookieHeader(rawCookieHeader))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("gemini_header_save_button")
                            ) {
                                Text("Validate and connect")
                            }
                        }
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = psid,
                                onValueChange = { psid = it.trim() },
                                label = { Text("__Secure-1PSID (required)") },
                                singleLine = true,
                                visualTransformation = if (revealTokens) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { revealTokens = !revealTokens }) {
                                        Icon(
                                            if (revealTokens) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (revealTokens) "Hide token" else "Show token"
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gemini_psid_input")
                            )
                            OutlinedTextField(
                                value = psidts,
                                onValueChange = { psidts = it.trim() },
                                label = { Text("__Secure-1PSIDTS (optional)") },
                                singleLine = true,
                                visualTransformation = if (revealTokens) VisualTransformation.None else PasswordVisualTransformation(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gemini_psidts_input")
                            )
                            Button(
                                enabled = !isValidating && psid.isNotBlank(),
                                onClick = {
                                    val map = linkedMapOf(GeminiWebProtocol.COOKIE_1PSID to psid)
                                    if (psidts.isNotBlank()) {
                                        map[GeminiWebProtocol.COOKIE_1PSIDTS] = psidts
                                    }
                                    validateAndSave(map)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("gemini_manual_save_button")
                            ) {
                                Text("Validate and connect")
                            }
                        }
                    }
                }
            }
        }
    }
}
