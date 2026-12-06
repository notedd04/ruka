package com.example.ui.components

import android.annotation.SuppressLint
import android.os.Message
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ai.ProviderHealth
import com.example.ai.ProviderId
import com.example.ai.PuterBridgeDiagnostics
import com.example.core.security.KeySourceStatus
import com.example.core.security.SecretProviderKey
import org.json.JSONObject

/**
 * Unified OpenRouter-style provider setup modal supporting:
 * - Gemini (Firebase App Check + Optional Personal AI Studio API Key)
 * - Puter (100% In-App Puter.js v2 SDK probe + Multi-Window In-App Sign-In + Auth Token Vault)
 * - OpenRouter / DeepSeek / xAI / Anthropic / OpenAI (AES-256 Encrypted Vault key setup)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderSetupSheet(
    providerId: ProviderId,
    health: ProviderHealth?,
    keyStatuses: List<KeySourceStatus>,
    puterDiagnostics: PuterBridgeDiagnostics?,
    isProbingPuter: Boolean,
    onProbePuter: (forceReload: Boolean) -> Unit,
    onSaveApiKey: (SecretProviderKey, String) -> Unit,
    onClearApiKey: (SecretProviderKey) -> Unit,
    onRefreshCatalog: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showPuterAuthDialog by remember { mutableStateOf(false) }

    val secretKey = remember(providerId) {
        when (providerId) {
            ProviderId.GEMINI -> SecretProviderKey.GEMINI
            ProviderId.POLLINATIONS -> SecretProviderKey.OPENROUTER
            ProviderId.OPENROUTER -> SecretProviderKey.OPENROUTER
            ProviderId.GROQ -> SecretProviderKey.GROQ
            ProviderId.CEREBRAS -> SecretProviderKey.CEREBRAS
            ProviderId.CLOUDFLARE -> SecretProviderKey.CLOUDFLARE
            ProviderId.DEEPSEEK -> SecretProviderKey.DEEPSEEK
            ProviderId.XAI -> SecretProviderKey.XAI
            ProviderId.ANTHROPIC -> SecretProviderKey.ANTHROPIC
            ProviderId.OPENAI -> SecretProviderKey.OPENAI
            ProviderId.PUTER -> SecretProviderKey.PUTER_TOKEN
            ProviderId.CUSTOM -> SecretProviderKey.OPENROUTER
        }
    }
    val keyStatus = keyStatuses.firstOrNull { it.providerKey == secretKey }

    var inputKey by remember(providerId) { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }

    LaunchedEffect(providerId) {
        if (providerId == ProviderId.PUTER) {
            onProbePuter(false)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            ProviderEmblemIcon(
                                providerId = providerId.id,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                accent = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Setup ${providerId.displayName}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (providerId == ProviderId.PUTER) {
                                "Optional in-app Puter.js v2 bridge (only needed if Puter is reachable)"
                            } else {
                                providerId.authDescription
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close setup")
                }
            }

            StudioCard(highlighted = health?.configured == true) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = if (health?.configured == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (health?.configured == true) "Connected" else "Setup Required",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (health?.configured == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = health?.statusMessage ?: "Checking provider state...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (providerId == ProviderId.PUTER) {
                StudioCard {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Optional Puter.js v2 Bridge", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Optional community bridge if Puter is accessible on your network. Gemini (via Firebase AI Logic) and OpenRouter (:free) work without Puter.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val diag = puterDiagnostics
                        if (isProbingPuter) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("Probing js.puter.com/v2/ SDK...", style = MaterialTheme.typography.bodySmall)
                            }
                        } else if (diag != null) {
                            Text(
                                text = buildString {
                                    append("• Script Loaded: ${if (diag.scriptLoaded) "Yes" else "No"}\n")
                                    append("• puter.ai Ready: ${if (diag.aiReady) "Yes" else "No"}\n")
                                    append("• In-App Session: ${if (diag.signedIn) "Signed in${if (diag.username.isNotBlank()) " (${diag.username})" else ""}" else "Guest mode"}")
                                    if (diag.hasStoredToken) append(" · Vault Token Saved")
                                    if (diag.errorDetail.isNotBlank()) append("\n• Detail: ${diag.errorDetail}")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { showPuterAuthDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("puter_sign_in_btn")
                            ) {
                                Icon(Icons.Outlined.AccountCircle, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Sign In In-App")
                            }
                            OutlinedButton(
                                onClick = { onProbePuter(true) },
                                enabled = !isProbingPuter,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("puter_reprobe_btn")
                            ) {
                                Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Verify SDK")
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (providerId) {
                    ProviderId.GEMINI -> {
                        Text(
                            text = "Optional Personal Gemini API Key",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Gemini models are automatically discovered and served via Firebase AI Logic with App Check. Only add a personal key if you want direct BYOK fallback.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ProviderId.POLLINATIONS -> {
                        Text(
                            text = "Keyless Free Text & Flux Image Gateway",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Pollinations works immediately without an API key for free OpenAI/DeepSeek routing and Flux image generation. Saving an OpenRouter or OpenAI key also boosts priority automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ProviderId.PUTER -> {
                        Text(
                            text = "Optional Puter Auth Token",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Auto-saved if you sign in above, or paste a token if you already have a Puter account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> {
                        Text(
                            text = "API Key (${secretKey.envVarName})",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = when (providerId) {
                                ProviderId.OPENROUTER -> "Get a free key at openrouter.ai/keys. Unlocks 30+ hosted & :free models."
                                ProviderId.GROQ -> "Get a free-tier key at console.groq.com/keys for instant Llama 3.3 70B & Qwen inference."
                                ProviderId.CEREBRAS -> "Get a free-tier key at cloud.cerebras.ai for high-speed Llama & Qwen inference."
                                ProviderId.CLOUDFLARE -> "Enter ACCOUNT_ID:API_TOKEN from dash.cloudflare.com (10,000 free daily Workers AI neurons)."
                                ProviderId.DEEPSEEK -> "Get a key at platform.deepseek.com for DeepSeek Chat & Reasoner."
                                ProviderId.XAI -> "Get an xAI API key at console.x.ai for Grok models."
                                ProviderId.ANTHROPIC -> "Get an Anthropic key at console.anthropic.com."
                                ProviderId.OPENAI -> "Get an OpenAI API key at platform.openai.com (unlocks Whisper STT & TTS-1 voices too)."
                                else -> "Stored locally using Android Keystore AES-256-GCM."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (keyStatus?.isConfigured == true) {
                    Text(
                        text = "Saved credential: ${keyStatus.maskedPreview} (${keyStatus.sourceLabel})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                OutlinedTextField(
                    value = inputKey,
                    onValueChange = { inputKey = it },
                    label = {
                        Text(
                            when {
                                providerId == ProviderId.PUTER && keyStatus?.isConfigured == true -> "Replace Puter token"
                                providerId == ProviderId.PUTER -> "Paste Puter auth token (optional)"
                                keyStatus?.isConfigured == true -> "Replace key"
                                else -> "Paste API key"
                            }
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { revealKey = !revealKey }) {
                            Icon(
                                imageVector = if (revealKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = "Toggle key visibility"
                            )
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("provider_setup_key_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            if (inputKey.isNotBlank()) {
                                onSaveApiKey(secretKey, inputKey)
                                inputKey = ""
                            }
                        },
                        enabled = inputKey.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("provider_setup_save_btn")
                    ) {
                        Text(if (providerId == ProviderId.PUTER) "Save Token" else "Save Key")
                    }
                    if (keyStatus?.isConfigured == true) {
                        OutlinedButton(
                            onClick = { onClearApiKey(secretKey) },
                            modifier = Modifier.testTag("provider_setup_clear_btn")
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onRefreshCatalog) {
                    Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Refresh Models")
                }
                TextButton(onClick = onDismiss) {
                    Text("Done")
                }
            }
        }
    }

    if (showPuterAuthDialog) {
        PuterInteractiveSignInDialog(
            onTokenExtracted = { token ->
                if (token.isNotBlank()) {
                    onSaveApiKey(SecretProviderKey.PUTER_TOKEN, token)
                }
            },
            onDismiss = {
                showPuterAuthDialog = false
                onProbePuter(true)
            }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PuterInteractiveSignInDialog(
    onTokenExtracted: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var mainWebView by remember { mutableStateOf<WebView?>(null) }
    var popupWebView by remember { mutableStateOf<WebView?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("In-App Puter Account", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Sign in cleanly inside AIO Mobile, then tap Done.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (popupWebView != null) {
                            TextButton(onClick = {
                                popupWebView?.destroy()
                                popupWebView = null
                            }) {
                                Text("Back")
                            }
                        }
                        Button(
                            onClick = {
                                CookieManager.getInstance().flush()
                                val wv = mainWebView
                                if (wv != null) {
                                    wv.evaluateJavascript(
                                        "(function(){try{return localStorage.getItem('puter.auth.token')||localStorage.getItem('auth_token')||'';}catch(e){return '';}})()"
                                    ) { raw ->
                                        val clean = runCatching {
                                            JSONObject("{\"v\":$raw}").optString("v", "")
                                        }.getOrElse { raw?.trim('"').orEmpty() }
                                        if (clean.isNotBlank() && clean != "null") {
                                            onTokenExtracted(clean)
                                        }
                                        onDismiss()
                                    }
                                } else {
                                    onDismiss()
                                }
                            },
                            modifier = Modifier.testTag("puter_auth_done_btn")
                        ) {
                            Text("Done")
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            CookieManager.getInstance().setAcceptCookie(true)
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.javaScriptCanOpenWindowsAutomatically = true
                                settings.setSupportMultipleWindows(true)
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webViewClient = WebViewClient()
                                webChromeClient = object : WebChromeClient() {
                                    override fun onCreateWindow(
                                        view: WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: Message?
                                    ): Boolean {
                                        val child = WebView(ctx).apply {
                                            settings.javaScriptEnabled = true
                                            settings.domStorageEnabled = true
                                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                            webViewClient = WebViewClient()
                                            webChromeClient = object : WebChromeClient() {
                                                override fun onCloseWindow(window: WebView?) {
                                                    popupWebView = null
                                                    window?.destroy()
                                                }
                                            }
                                        }
                                        popupWebView = child
                                        val transport = resultMsg?.obj as? WebView.WebViewTransport
                                        transport?.webView = child
                                        resultMsg?.sendToTarget()
                                        return true
                                    }

                                    override fun onCloseWindow(window: WebView?) {
                                        popupWebView = null
                                    }
                                }
                                loadUrl("https://puter.com/")
                                mainWebView = this
                            }
                        }
                    )

                    popupWebView?.let { activePopup ->
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { activePopup }
                        )
                    }
                }
            }
        }
    }
}
