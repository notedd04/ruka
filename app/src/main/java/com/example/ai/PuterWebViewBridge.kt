package com.example.ai

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.SecretProviderKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class PuterBridgeDiagnostics(
    val scriptLoaded: Boolean,
    val puterDefined: Boolean,
    val aiReady: Boolean,
    val signedIn: Boolean,
    val username: String,
    val hasStoredToken: Boolean = false,
    val errorDetail: String = ""
)

class PuterWebViewBridge(
    context: Context,
    private val keyVault: EncryptedKeyVault? = null
) : ProviderAdapter {

    override val providerId: ProviderId = ProviderId.PUTER

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var webView: WebView? = null

    @Volatile
    private var pageReady = CompletableDeferred<Boolean>()

    @Volatile
    private var sdkVerifiedReady: Boolean = false

    @Volatile
    private var sessionSignedIn: Boolean = false

    @Volatile
    private var lastDiagnosticsMessage: String = "Runs 100% in-app (no PC needed). Tap Sign In In-App only if prompted."

    private val pendingCallbacks = ConcurrentHashMap<String, CompletableDeferred<String>>()

    private val baselineModels = listOf(
        CatalogModel(
            id = "claude-sonnet-4",
            providerId = ProviderId.PUTER,
            displayName = "Puter · Claude Sonnet 4",
            description = "Free in-app Claude Sonnet 4 reasoning & coding via embedded Puter.js v2.",
            contextLength = 200_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING, ModelCapability.REASONING),
            notes = "100% in-app Puter.js v2 session — no PC or external browser required."
        ),
        CatalogModel(
            id = "claude-3-7-sonnet",
            providerId = ProviderId.PUTER,
            displayName = "Puter · Claude 3.7 Sonnet",
            description = "Free in-app Anthropic Claude 3.7 Sonnet via embedded Puter.js v2.",
            contextLength = 200_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING, ModelCapability.REASONING),
            notes = "100% in-app Puter.js v2 session."
        ),
        CatalogModel(
            id = "deepseek-chat",
            providerId = ProviderId.PUTER,
            displayName = "Puter · DeepSeek V3",
            description = "Free in-app DeepSeek V3 coding and analysis model via Puter.js v2.",
            contextLength = 64_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING),
            notes = "100% in-app Puter.js v2 session."
        ),
        CatalogModel(
            id = "deepseek-reasoner",
            providerId = ProviderId.PUTER,
            displayName = "Puter · DeepSeek R1 Reasoner",
            description = "Free in-app DeepSeek R1 chain-of-thought reasoning via Puter.js v2.",
            contextLength = 64_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.REASONING, ModelCapability.CODING),
            notes = "100% in-app Puter.js v2 session."
        ),
        CatalogModel(
            id = "gpt-4o-mini",
            providerId = ProviderId.PUTER,
            displayName = "Puter · GPT-4o Mini",
            description = "Fast in-app Puter.js v2 session model.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.FAST, ModelCapability.CODING),
            notes = "100% in-app Puter.js v2 session."
        ),
        CatalogModel(
            id = "o3-mini",
            providerId = ProviderId.PUTER,
            displayName = "Puter · o3-mini",
            description = "Compact reasoning & STEM solver via in-app Puter.js v2.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.REASONING, ModelCapability.CODING),
            notes = "100% in-app Puter.js v2 session."
        )
    )

    @Volatile
    private var cachedModels: List<CatalogModel> = baselineModels

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun ensureInitialized(forceReload: Boolean = false): Boolean = withContext(Dispatchers.Main) {
        try {
            if (forceReload) {
                runCatching { webView?.destroy() }
                webView = null
                pageReady = CompletableDeferred()
                sdkVerifiedReady = false
            }
            if (webView != null && pageReady.isCompleted) {
                val ok = runCatching { pageReady.await() }.getOrDefault(false)
                applyVaultTokenToWebView()
                return@withContext ok
            }

            val cookieManager = runCatching {
                CookieManager.getInstance().apply { setAcceptCookie(true) }
            }.getOrNull()

            val deferred = pageReady
            if (webView == null) {
                val wv = WebView(appContext).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.setSupportMultipleWindows(true)
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    runCatching { cookieManager?.setAcceptThirdPartyCookies(this, true) }
                    addJavascriptInterface(JsBridge(), "AioPuterBridge")
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (!deferred.isCompleted) deferred.complete(true)
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (request?.isForMainFrame == true && !deferred.isCompleted) {
                                deferred.complete(false)
                            }
                        }
                    }
                }
                webView = wv
                val html = """
                    <!DOCTYPE html>
                    <html>
                    <head>
                      <meta charset="utf-8"/>
                      <script>
                        window.__puterScriptOk = false;
                        window.__puterScriptErr = "";
                        function injectPuterScript() {
                          return new Promise((resolve) => {
                            if (typeof puter !== 'undefined' && puter.ai) {
                              window.__puterScriptOk = true;
                              resolve(true);
                              return;
                            }
                            const s = document.createElement('script');
                            s.src = 'https://js.puter.com/v2/';
                            s.async = true;
                            s.onload = () => { window.__puterScriptOk = true; resolve(true); };
                            s.onerror = () => { window.__puterScriptErr = 'Network blocked or https://js.puter.com/v2/ failed to load'; resolve(false); };
                            document.head.appendChild(s);
                          });
                        }

                        async function waitForPuter() {
                          if (typeof puter === 'undefined' || !puter.ai) {
                            await injectPuterScript();
                          }
                          for (let i = 0; i < 80; i++) {
                            if (typeof puter !== 'undefined' && puter.ai && typeof puter.ai.chat === 'function') {
                              return true;
                            }
                            await new Promise(r => setTimeout(r, 120));
                          }
                          return (typeof puter !== 'undefined' && !!puter.ai && typeof puter.ai.chat === 'function');
                        }

                        window.aioInjectAuthToken = async function(token) {
                          try {
                            if (!token) return;
                            try {
                              localStorage.setItem('puter.auth.token', token);
                              localStorage.setItem('auth_token', token);
                            } catch (_) {}
                            const ready = await waitForPuter();
                            if (ready && typeof puter.setAuthToken === 'function') {
                              puter.setAuthToken(token);
                            }
                          } catch (_) {}
                        };

                        function extractPuterText(resp) {
                          if (!resp) return "";
                          if (typeof resp === 'string') return resp;
                          if (resp.error) {
                            throw new Error(resp.error.message || JSON.stringify(resp.error));
                          }
                          if (resp.message) {
                            const c = resp.message.content;
                            if (typeof c === 'string') return c;
                            if (Array.isArray(c)) {
                              return c.map(p => (typeof p === 'string' ? p : (p && p.text ? p.text : ''))).join('');
                            }
                          }
                          if (typeof resp.text === 'string') return resp.text;
                          if (Array.isArray(resp.choices) && resp.choices[0] && resp.choices[0].message) {
                            return resp.choices[0].message.content || "";
                          }
                          return String(resp);
                        }

                        function looksLikeAuthChallenge(msg) {
                          const low = (msg || "").toLowerCase();
                          return low.includes('auth') || low.includes('sign in') || low.includes('login') || low.includes('401') || low.includes('token') || low.includes('popup');
                        }

                        window.aioProbeStatus = async function(reqId) {
                          try {
                            const ready = await waitForPuter();
                            let signedIn = false;
                            let username = "";
                            if (ready && puter.auth && typeof puter.auth.isSignedIn === 'function') {
                              try {
                                signedIn = !!(await puter.auth.isSignedIn());
                                if (signedIn && puter.auth.getUser) {
                                  const u = await puter.auth.getUser();
                                  username = (u && (u.username || u.email)) ? (u.username || u.email) : "";
                                }
                              } catch (_) {}
                            }
                            AioPuterBridge.onResult(reqId, JSON.stringify({
                              ok: ready,
                              scriptLoaded: !!window.__puterScriptOk || (typeof puter !== 'undefined'),
                              puterDefined: typeof puter !== 'undefined',
                              aiReady: ready,
                              signedIn: signedIn,
                              username: username,
                              error: ready ? "" : (window.__puterScriptErr || "puter.ai SDK did not initialize")
                            }));
                          } catch (e) {
                            AioPuterBridge.onResult(reqId, JSON.stringify({
                              ok: false,
                              scriptLoaded: false,
                              puterDefined: false,
                              aiReady: false,
                              signedIn: false,
                              username: "",
                              error: String(e)
                            }));
                          }
                        };

                        window.aioListModels = async function(reqId) {
                          try {
                            const ready = await waitForPuter();
                            if (!ready || typeof puter.ai.listModels !== 'function') {
                              AioPuterBridge.onResult(reqId, JSON.stringify({
                                ok: false,
                                error: window.__puterScriptErr || "Puter.js SDK (puter.ai) is not loaded."
                              }));
                              return;
                            }
                            const list = await puter.ai.listModels();
                            AioPuterBridge.onResult(reqId, JSON.stringify({ok: true, data: list}));
                          } catch (e) {
                            AioPuterBridge.onResult(reqId, JSON.stringify({ok: false, error: String(e)}));
                          }
                        };

                        window.aioRunChat = async function(reqId, prompt, modelId) {
                          try {
                            const ready = await waitForPuter();
                            if (!ready) {
                              AioPuterBridge.onResult(reqId, JSON.stringify({
                                ok: false,
                                requiresAuth: false,
                                error: window.__puterScriptErr || "Puter SDK not loaded. Open Model Library > Setup Puter to verify."
                              }));
                              return;
                            }
                            const resp = await puter.ai.chat(prompt, { model: modelId });
                            const text = extractPuterText(resp);
                            AioPuterBridge.onResult(reqId, JSON.stringify({ok: true, text: text}));
                          } catch (e) {
                            const msg = (e && e.message) ? e.message : String(e);
                            AioPuterBridge.onResult(reqId, JSON.stringify({
                              ok: false,
                              requiresAuth: looksLikeAuthChallenge(msg),
                              error: msg
                            }));
                          }
                        };

                        window.aioGenerateImage = async function(reqId, prompt, modelId) {
                          try {
                            const ready = await waitForPuter();
                            if (!ready || typeof puter.ai.txt2img !== 'function') {
                              AioPuterBridge.onResult(reqId, JSON.stringify({
                                ok: false,
                                requiresAuth: false,
                                error: window.__puterScriptErr || "Puter txt2img is unavailable."
                              }));
                              return;
                            }
                            const opts = (modelId && modelId !== 'auto') ? { model: modelId } : undefined;
                            const imgEl = opts ? await puter.ai.txt2img(prompt, opts) : await puter.ai.txt2img(prompt);
                            const src = imgEl && imgEl.src ? imgEl.src : "";
                            if (!src) {
                              AioPuterBridge.onResult(reqId, JSON.stringify({ ok: false, error: "Puter txt2img returned empty image source." }));
                              return;
                            }
                            if (src.startsWith("data:")) {
                              const commaIdx = src.indexOf(",");
                              const b64 = commaIdx >= 0 ? src.substring(commaIdx + 1) : src;
                              AioPuterBridge.onResult(reqId, JSON.stringify({ ok: true, imageBase64: b64 }));
                              return;
                            }
                            const resp = await fetch(src);
                            const buf = await resp.arrayBuffer();
                            const bytes = new Uint8Array(buf);
                            let bin = "";
                            const chunk = 0x8000;
                            for (let i = 0; i < bytes.length; i += chunk) {
                              bin += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
                            }
                            AioPuterBridge.onResult(reqId, JSON.stringify({ ok: true, imageBase64: btoa(bin) }));
                          } catch (e) {
                            const msg = (e && e.message) ? e.message : String(e);
                            AioPuterBridge.onResult(reqId, JSON.stringify({
                              ok: false,
                              requiresAuth: looksLikeAuthChallenge(msg),
                              error: msg
                            }));
                          }
                        };

                        window.aioSpeakText = async function(reqId, text, provider, voice) {
                          try {
                            const ready = await waitForPuter();
                            if (!ready || typeof puter.ai.txt2speech !== 'function') {
                              AioPuterBridge.onResult(reqId, JSON.stringify({
                                ok: false,
                                requiresAuth: false,
                                error: window.__puterScriptErr || "Puter txt2speech is not loaded yet."
                              }));
                              return;
                            }
                            const opts = {};
                            if (provider) opts.provider = provider;
                            if (voice) opts.voice = voice;
                            const audioEl = await puter.ai.txt2speech(text, opts);
                            const src = audioEl && audioEl.src ? audioEl.src : "";
                            if (!src) {
                              AioPuterBridge.onResult(reqId, JSON.stringify({ ok: false, error: "Puter returned empty audio stream." }));
                              return;
                            }
                            const resp = await fetch(src);
                            const buf = await resp.arrayBuffer();
                            const bytes = new Uint8Array(buf);
                            let bin = "";
                            const chunk = 0x8000;
                            for (let i = 0; i < bytes.length; i += chunk) {
                              bin += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
                            }
                            const b64 = btoa(bin);
                            AioPuterBridge.onResult(reqId, JSON.stringify({ ok: true, audioBase64: b64 }));
                          } catch (e) {
                            const msg = (e && e.message) ? e.message : String(e);
                            AioPuterBridge.onResult(reqId, JSON.stringify({
                              ok: false,
                              requiresAuth: looksLikeAuthChallenge(msg),
                              error: msg
                            }));
                          }
                        };
                      </script>
                    </head>
                    <body></body>
                    </html>
                """.trimIndent()
                wv.loadDataWithBaseURL("https://puter.com/", html, "text/html", "UTF-8", null)
            }
            val ok = withTimeout(15_000L) { deferred.await() }
            applyVaultTokenToWebView()
            ok
        } catch (_: Throwable) {
            false
        }
    }

    private fun applyVaultTokenToWebView() {
        val token = keyVault?.getKey(SecretProviderKey.PUTER_TOKEN).orEmpty().trim()
        if (token.isNotBlank()) {
            mainHandler.post {
                webView?.evaluateJavascript("window.aioInjectAuthToken && window.aioInjectAuthToken(${JSONObject.quote(token)})", null)
            }
        }
    }

    private inner class JsBridge {
        @JavascriptInterface
        fun onResult(reqId: String, jsonPayload: String) {
            pendingCallbacks.remove(reqId)?.complete(jsonPayload)
        }
    }

    suspend fun probeBridgeStatus(forceReload: Boolean = false): PuterBridgeDiagnostics {
        val hasToken = keyVault?.getKey(SecretProviderKey.PUTER_TOKEN)?.isNotBlank() == true
        return try {
            ensureInitialized(forceReload = forceReload)
            val reqId = UUID.randomUUID().toString()
            val deferred = CompletableDeferred<String>()
            pendingCallbacks[reqId] = deferred
            mainHandler.post {
                webView?.evaluateJavascript("window.aioProbeStatus(${JSONObject.quote(reqId)})", null)
            }
            val raw = withTimeout(16_000L) { deferred.await() }
            val json = JSONObject(raw)
            val aiReady = json.optBoolean("aiReady", false)
            val signedIn = json.optBoolean("signedIn", false) || hasToken
            val username = json.optString("username", "")
            val err = json.optString("error", "")
            sdkVerifiedReady = aiReady
            sessionSignedIn = signedIn
            lastDiagnosticsMessage = when {
                aiReady && signedIn -> "In-app Puter SDK ready · Signed in${if (username.isNotBlank()) " as $username" else ""}"
                aiReady -> "In-app Puter SDK active · Guest / zero-setup mode ready"
                else -> err.ifBlank { "Puter SDK failed to initialize" }
            }
            PuterBridgeDiagnostics(
                scriptLoaded = json.optBoolean("scriptLoaded", false),
                puterDefined = json.optBoolean("puterDefined", false),
                aiReady = aiReady,
                signedIn = signedIn,
                username = username,
                hasStoredToken = hasToken,
                errorDetail = err
            )
        } catch (e: Exception) {
            sdkVerifiedReady = false
            lastDiagnosticsMessage = e.localizedMessage ?: "Puter bridge timeout"
            PuterBridgeDiagnostics(
                scriptLoaded = false,
                puterDefined = false,
                aiReady = false,
                signedIn = hasToken,
                username = "",
                hasStoredToken = hasToken,
                errorDetail = lastDiagnosticsMessage
            )
        }
    }

    suspend fun generateImageViaPuter(
        prompt: String,
        modelId: String = "auto"
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        try {
            ensureInitialized()
            val reqId = UUID.randomUUID().toString()
            val deferred = CompletableDeferred<String>()
            pendingCallbacks[reqId] = deferred
            mainHandler.post {
                val js = "window.aioGenerateImage(${JSONObject.quote(reqId)}, ${JSONObject.quote(prompt.take(1500))}, ${JSONObject.quote(modelId)})"
                webView?.evaluateJavascript(js, null)
            }
            val raw = withTimeout(60_000L) { deferred.await() }
            val json = JSONObject(raw)
            if (!json.optBoolean("ok")) {
                val baseErr = json.optString("error", "Puter txt2img failed.")
                val hint = if (json.optBoolean("requiresAuth", false)) {
                    " (Sign in inside AIO via Setup Puter to continue free cloud image generation.)"
                } else ""
                return@withContext Result.failure(IllegalStateException(baseErr + hint))
            }
            val b64 = json.optString("imageBase64", "")
            if (b64.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Puter returned empty image payload."))
            }
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: return@withContext Result.failure(IllegalStateException("Unable to decode generated image."))
            Result.success(bmp)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun synthesizeSpeechViaPuter(
        text: String,
        provider: String = "openai",
        voice: String = "nova"
    ): Result<ByteArray> {
        return try {
            ensureInitialized()
            val reqId = UUID.randomUUID().toString()
            val deferred = CompletableDeferred<String>()
            pendingCallbacks[reqId] = deferred
            val cleanText = text.take(2800)
            mainHandler.post {
                val js = "window.aioSpeakText(${JSONObject.quote(reqId)}, ${JSONObject.quote(cleanText)}, ${JSONObject.quote(provider)}, ${JSONObject.quote(voice)})"
                webView?.evaluateJavascript(js, null)
            }
            val raw = withTimeout(30_000L) { deferred.await() }
            val json = JSONObject(raw)
            if (!json.optBoolean("ok")) {
                return Result.failure(IllegalStateException(json.optString("error", "Puter txt2speech failed.")))
            }
            val b64 = json.optString("audioBase64", "")
            if (b64.isBlank()) {
                return Result.failure(IllegalStateException("Puter returned empty audio payload."))
            }
            Result.success(Base64.decode(b64, Base64.DEFAULT))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun checkHealth(): ProviderHealth {
        return ProviderHealth(
            providerId = ProviderId.PUTER,
            configured = sdkVerifiedReady,
            availableModelCount = cachedModels.size,
            statusMessage = lastDiagnosticsMessage
        )
    }

    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> {
        if (!forceRefresh && cachedModels.size > baselineModels.size && sdkVerifiedReady) {
            return Result.success(cachedModels)
        }
        return try {
            val probe = probeBridgeStatus(forceReload = forceRefresh)
            if (!probe.aiReady) {
                return Result.success(cachedModels)
            }
            val reqId = UUID.randomUUID().toString()
            val deferred = CompletableDeferred<String>()
            pendingCallbacks[reqId] = deferred
            mainHandler.post {
                webView?.evaluateJavascript("window.aioListModels(${JSONObject.quote(reqId)})", null)
            }
            val raw = withTimeout(16_000L) { deferred.await() }
            val json = JSONObject(raw)
            if (json.optBoolean("ok")) {
                val arr = json.optJSONArray("data") ?: JSONArray()
                val dynamicList = (0 until arr.length()).mapNotNull { idx ->
                    val item = arr.opt(idx)
                    val id = when (item) {
                        is String -> item
                        is JSONObject -> item.optString("id").ifBlank { item.optString("name") }
                        else -> ""
                    }
                    if (id.isBlank()) null else CatalogModel(
                        id = id,
                        providerId = ProviderId.PUTER,
                        displayName = "Puter · $id",
                        description = "Live in-app Puter.js v2 model ($id).",
                        contextLength = 128_000,
                        promptPricePerMillion = 0.0,
                        completionPricePerMillion = 0.0,
                        isFree = true,
                        capabilities = inferPuterCapabilities(id),
                        notes = "Runs 100% in-app via Puter.js v2 bridge."
                    )
                }
                if (dynamicList.isNotEmpty()) {
                    cachedModels = (baselineModels + dynamicList).distinctBy { it.id }
                }
            }
            Result.success(cachedModels)
        } catch (_: Exception) {
            Result.success(cachedModels)
        }
    }

    override fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent> = flow {
        try {
            ensureInitialized()
            val reqId = UUID.randomUUID().toString()
            val deferred = CompletableDeferred<String>()
            pendingCallbacks[reqId] = deferred

            val compacted = ConversationContextCompactor.compactForRequest(
                messages = request.messages,
                systemPrompt = request.systemPrompt,
                model = request.model
            )

            val promptText = buildString {
                if (request.systemPrompt.isNotBlank()) {
                    append("[System Instructions]\n${request.systemPrompt}\n\n")
                }
                compacted.turns.forEach {
                    append("${it.role.uppercase()}: ${it.content}\n")
                }
            }

            mainHandler.post {
                val js = "window.aioRunChat(${JSONObject.quote(reqId)}, ${JSONObject.quote(promptText)}, ${JSONObject.quote(request.model.id)})"
                webView?.evaluateJavascript(js, null)
            }

            val raw = withTimeout(75_000L) { deferred.await() }
            val obj = JSONObject(raw)
            if (!obj.optBoolean("ok")) {
                val baseErr = obj.optString("error", "Puter bridge failed.")
                val err = if (obj.optBoolean("requiresAuth", false)) {
                    "$baseErr — Tap 'Sign In In-App (Puter)' in Model Library or Settings to activate your free session inside AIO."
                } else baseErr
                lastDiagnosticsMessage = err
                emit(NormalizedStreamEvent.Error(err))
                return@flow
            }
            sdkVerifiedReady = true
            val cleanText = obj.optString("text", "").trim()
            if (cleanText.isBlank()) {
                emit(NormalizedStreamEvent.Error("Puter returned an empty reply. Try in-app Sign In via Setup Puter or pick another model."))
                return@flow
            }
            emit(NormalizedStreamEvent.Delta(cleanText))
            emit(
                NormalizedStreamEvent.Completed(
                    fullText = cleanText,
                    estimatedTokens = (cleanText.length / 4).coerceAtLeast(1)
                )
            )
        } catch (e: Exception) {
            sdkVerifiedReady = false
            val msg = e.localizedMessage ?: "Puter bridge invocation failed."
            lastDiagnosticsMessage = msg
            emit(NormalizedStreamEvent.Error(msg))
        }
    }

    private fun inferPuterCapabilities(id: String): Set<ModelCapability> {
        val lower = id.lowercase()
        val caps = mutableSetOf(ModelCapability.TEXT)
        if ("claude" in lower || "deepseek" in lower || "coder" in lower || "gpt" in lower) {
            caps.add(ModelCapability.CODING)
        }
        if ("r1" in lower || "reason" in lower || "o3" in lower || "claude" in lower || "think" in lower) {
            caps.add(ModelCapability.REASONING)
        }
        if ("mini" in lower || "flash" in lower || "haiku" in lower) {
            caps.add(ModelCapability.FAST)
        }
        return caps
    }
}
