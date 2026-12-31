package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.ui.components.CreationThumbnailStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs

data class CreationInspectionReport(
    val contentHash: String,
    val thumbFile: File?,
    val screenshotPngBytes: ByteArray?,
    val runtimeErrors: List<String>,
    val isBlankScreen: Boolean,
    val hasHorizontalOverflow: Boolean,
    val overflowDeltaPx: Int,
    val hasCollapsedCanvas: Boolean,
    val minCanvasHeightPx: Int,
    val domTextLength: Int,
    val interactionTested: Boolean = false,
    val interactionResponsive: Boolean = true,
    val testedControlLabel: String = "",
    val screensVerified: Int = 1,
    val controlsTested: Int = 0,
    val emojiUiCount: Int = 0,
    val playtestSummary: String = "",
    val hasTopHudOverlap: Boolean = false,
    val overlapDescription: String = "",
    val brokenImagesCount: Int = 0,
    val smallTargetsCount: Int = 0,
    val mojibakeCount: Int = 0,
    val missingExternalDependencies: List<String> = emptyList(),
    val webglSkippedSoftwareLayer: Boolean = false
) {
    val hasIssues: Boolean
        get() = runtimeErrors.isNotEmpty() ||
            isBlankScreen ||
            hasCollapsedCanvas ||
            (hasHorizontalOverflow && overflowDeltaPx >= 18) ||
            (interactionTested && !interactionResponsive) ||
            mojibakeCount > 0 ||
            brokenImagesCount > 0 ||
            hasTopHudOverlap

    fun diagnosticSummary(): String = buildString {
        if (runtimeErrors.isNotEmpty()) {
            append("JavaScript runtime/syntax errors:\n")
            runtimeErrors.take(6).forEach { append("- ").append(it).append("\n") }
        }
        if (isBlankScreen) {
            append("- Rendered first frame is essentially blank / single solid color (ensure visible UI/title/game canvas paints immediately on load, without waiting for user tap or unsupported CSS like standalone 100dvh).\n")
        }
        if (hasCollapsedCanvas) {
            append("- A primary <canvas> collapsed to ${minCanvasHeightPx}px tall (<=155px). Give html, body, and every ancestor explicit `height: 100%; height: 100vh;` (never only `min-height: 100%`) and resize canvas backing pixels from `Math.max(rect.height, window.innerHeight)`.\n")
        }
        if (hasHorizontalOverflow && overflowDeltaPx >= 18) {
            append("- Horizontal overflow detected at mobile width (+${overflowDeltaPx}px wider than viewport). Use `box-sizing: border-box`, `max-width: 100%`, `grid-template-columns: repeat(N, minmax(0, 1fr))`, and `flex-wrap: wrap` on toolbars.\n")
        }
        if (hasTopHudOverlap) {
            val detail = overlapDescription.ifBlank { "Overlapping HUD or control elements detected." }
            append("- Layout collision detected: $detail Add `padding-top: max(12px, env(safe-area-inset-top))` on top HUD bars and ensure overlays/prompts never cover interactive buttons.\n")
        }
        if (interactionTested && !interactionResponsive) {
            val targetName = testedControlLabel.ifBlank { "primary interactive control" }
            append("- Real-time playtest clicked `$targetName` and observed zero DOM, state, or visual change (likely dead/unwired handler). Wire real event listeners and scene transitions across screens.\n")
        }
        if (emojiUiCount > 0) {
            append("- UI warning: found $emojiUiCount Unicode emoji(s) used in buttons/HUD text (prefer crisp inline `<svg viewBox=\"0 0 24 24\">` vector icons unless requested).\n")
        }
        if (mojibakeCount > 0) {
            append("- Corrupted Unicode replacement characters (\uFFFD / mojibake) detected in source markup. Ensure clean UTF-8 encoding.\n")
        }
        if (brokenImagesCount > 0) {
            append("- $brokenImagesCount broken image(s) detected (naturalWidth === 0). Use inline SVG or valid bundled/data image URIs.\n")
        }
        if (smallTargetsCount > 0) {
            append("- $smallTargetsCount interactive control(s) smaller than the 48dp (44px) touch target standard. Ensure buttons have min-width: 48px and min-height: 48px.\n")
        }
        if (missingExternalDependencies.isNotEmpty()) {
            append("- Blocked ${missingExternalDependencies.size} external CDN URL(s) in offline sandbox (use local vendor/ bundles): ${missingExternalDependencies.take(4).joinToString(", ")}\n")
        }
    }.trim()
}

/**
 * Renders newly generated HTML/AIO creations in an offscreen Android [WebView] using software
 * layout + [Canvas] draw (compatible with Android 7.0 / 8.1+ API 24–36 with zero foreground
 * overlay flicker). Captures a real screenshot thumbnail directly into [CreationThumbnailStore]
 * and inspects runtime errors, blank frames, collapsed canvases, and horizontal overflow.
 */
object OffscreenCreationInspector {

    // Landscape and portrait offscreen inspection viewports
    private const val CAPTURE_WIDTH_PX = 800
    private const val CAPTURE_HEIGHT_PX = 500
    private const val PORTRAIT_CAPTURE_WIDTH_PX = 480
    private const val PORTRAIT_CAPTURE_HEIGHT_PX = 800
    private const val NARROW_CHECK_WIDTH_PX = 360
    private const val NARROW_CHECK_HEIGHT_PX = 640

    private fun recordInspectError(
        errors: CopyOnWriteArrayList<String>,
        msg: String?,
        rawHtml: String? = null,
        instrumentedHtml: String? = null
    ) {
        val clean = msg?.trim().orEmpty().take(240)
        val lower = clean.lowercase()
        val benign = lower.contains("resizeobserver loop") ||
            lower.contains("favicon") ||
            lower.contains("audiocontext was not allowed to start") ||
            lower.contains("play() request was interrupted")
        if (!benign && clean.isNotEmpty()) {
            val mappedMsg = if (rawHtml != null && instrumentedHtml != null) {
                Regex("""\(L(\d+)\)""").replace(clean) { m ->
                    val lineNo = m.groupValues[1].toIntOrNull() ?: return@replace m.value
                    val userLine = LegacyHtmlNormalizer.mapRuntimeLineToUserLine(rawHtml, instrumentedHtml, lineNo)
                    "(L$userLine)"
                }
            } else clean
            if (errors.size < 12 && mappedMsg !in errors) {
                errors.add(mappedMsg)
            }
        }
    }

    private val THREE_JS_REGEX = Regex("""\bTHREE\s*\.\s*(Scene|WebGLRenderer|PerspectiveCamera)|from\s+['"]three(?:/addons/[^'"]*)?['"]|three(?:\.module)?(?:\.min)?\.js""")

    /**
     * Runs an offscreen render, saves the captured thumbnail PNG to [CreationThumbnailStore],
     * and returns layout/runtime diagnostics. Always returns safely on timeout or WebView failure.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun inspectAndCapture(
        context: Context,
        compiledHtml: String,
        contentHash: String,
        timeoutMs: Long = 5_200L,
        projectIdOrSlug: String? = null,
        emojiRequested: Boolean = false
    ): CreationInspectionReport? {
        if (compiledHtml.isBlank()) return null

        val vfs = AioSandboxVfs(context.applicationContext)
        val projectLoader = ProjectWebViewLoader(context.applicationContext, vfs)
        val preflight = projectIdOrSlug?.takeIf { it.isNotBlank() }?.let { projectLoader.preflightProject(it) }?.takeIf { it.ok && it.manifest != null }
        val baseOriginUrl = preflight?.manifest?.projectOriginBaseUrl() ?: LegacyHtmlNormalizer.LEGACY_ORIGIN_BASE_URL

        val isLandscapeHint = Regex(
            """<meta[^>]*aio-orientation[^>]*landscape""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(compiledHtml)
        val hasExplicitWebGlContext = Regex(
            """getContext\s*\(\s*['"]webgl2?['"]""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(compiledHtml)
        val hasMuseMotion = compiledHtml.contains("muse-motion", ignoreCase = true) ||
            compiledHtml.contains("window.Muse", ignoreCase = true) ||
            compiledHtml.contains("Muse.createPlayer", ignoreCase = false)
        val isWebGlScene = THREE_JS_REGEX.containsMatchIn(compiledHtml) ||
            compiledHtml.contains("ShaderMaterial", ignoreCase = true) ||
            (!hasMuseMotion && (hasExplicitWebGlContext || compiledHtml.contains("webgl2", ignoreCase = true)))

        val renderW = if (isLandscapeHint) CAPTURE_WIDTH_PX else PORTRAIT_CAPTURE_WIDTH_PX
        val renderH = if (isLandscapeHint) CAPTURE_HEIGHT_PX else PORTRAIT_CAPTURE_HEIGHT_PX

        val instrumentedHtml = injectHeadProbe(
            LegacyHtmlNormalizer.ensurePlayableHtml(compiledHtml),
            viewportW = renderW,
            viewportH = renderH
        )

        return withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main) {
                var webView: WebView? = null
                try {
                    val errors = CopyOnWriteArrayList<String>()
                    val missingDeps = CopyOnWriteArrayList<String>()
                    val pageReady = CompletableDeferred<Unit>()

                    webView = WebView(context.applicationContext).apply {
                        setBackgroundColor(android.graphics.Color.parseColor("#060A14"))
                        // Hardware layer preserves WebGL contexts; software layer guarantees DOM/2D offscreen capture
                        setLayerType(
                            if (isWebGlScene) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_SOFTWARE,
                            null
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadWithOverviewMode = false
                        settings.useWideViewPort = true
                        settings.textZoom = 100
                        settings.mediaPlaybackRequiresUserGesture = true
                        settings.loadsImagesAutomatically = true
                        settings.blockNetworkImage = false
                        settings.cacheMode = WebSettings.LOAD_NO_CACHE
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            settings.safeBrowsingEnabled = true
                        }

                        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                            WebViewCompat.addWebMessageListener(
                                this,
                                "__aioInspectPort",
                                WebViewBridgeSecurity.ALLOWED_ORIGIN_RULES
                            ) { _, message, sourceOrigin, _, _ ->
                                if (!WebViewBridgeSecurity.isAllowedBridgeOrigin(sourceOrigin)) return@addWebMessageListener
                                recordInspectError(errors, message.data, compiledHtml, instrumentedHtml)
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(cm: ConsoleMessage?): Boolean {
                                if (cm != null && cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                                    val raw = cm.message().orEmpty()
                                    val lower = raw.lowercase()
                                    val benign = lower.contains("resizeobserver loop") ||
                                        lower.contains("favicon") ||
                                        lower.contains("audiocontext was not allowed to start") ||
                                        lower.contains("play() request was interrupted")
                                    if (!benign) {
                                        val rawLine = cm.lineNumber()
                                        val userLine = LegacyHtmlNormalizer.mapRuntimeLineToUserLine(compiledHtml, instrumentedHtml, rawLine)
                                        val msg = "$raw (L$userLine)".take(240)
                                        if (errors.size < 12 && msg !in errors) errors.add(msg)
                                    }
                                }
                                return true
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val reqUri = request?.url
                                val url = reqUri?.toString().orEmpty()
                                if (preflight != null && ProjectWebViewLoader.resolveHostSlug(reqUri) != null) {
                                    val served = projectLoader.interceptRequest(
                                        request = request,
                                        expectedProjectSlug = preflight.manifest?.slug,
                                        expectedRevision = preflight.manifest?.currentRevision ?: 1,
                                        onDiagnosticError = { diag -> recordInspectError(errors, diag) }
                                    )
                                    if (served != null) return served
                                }
                                val bundledPath = reqUri?.let { com.example.GameWindowActivity.resolveBundledVendorAssetPath(it) }
                                if (bundledPath != null) {
                                    val mime = ProjectWebViewLoader.mimeTypeForPath(bundledPath)
                                    val stream = runCatching { context.applicationContext.assets.open(bundledPath) }.getOrNull()
                                    if (stream != null) {
                                        val cors = ProjectWebViewLoader.corsHeadersForVendorAsset()
                                        return WebResourceResponse(mime, "UTF-8", 200, "OK", cors, stream)
                                    }
                                }
                                // Block external network fetches during offline sandbox inspection with honest 404 + telemetry
                                if (url.startsWith("http://") || url.startsWith("https://")) {
                                    if (!url.startsWith(LegacyHtmlNormalizer.LEGACY_ORIGIN_BASE_URL) && !url.startsWith(baseOriginUrl)) {
                                        if (missingDeps.size < 16 && url !in missingDeps) {
                                            missingDeps.add(url)
                                        }
                                        return WebResourceResponse(
                                            "text/plain",
                                            "UTF-8",
                                            404,
                                            "Blocked External Dependency",
                                            emptyMap(),
                                            ByteArrayInputStream(ByteArray(0))
                                        )
                                    }
                                }
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (!pageReady.isCompleted) pageReady.complete(Unit)
                            }

                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: android.webkit.RenderProcessGoneDetail?
                            ): Boolean {
                                errors.add("WebView renderer exited during offscreen inspection")
                                if (!pageReady.isCompleted) pageReady.complete(Unit)
                                runCatching { view?.destroy() }
                                return true
                            }
                        }
                    }

                    val wSpec = View.MeasureSpec.makeMeasureSpec(renderW, View.MeasureSpec.EXACTLY)
                    val hSpec = View.MeasureSpec.makeMeasureSpec(renderH, View.MeasureSpec.EXACTLY)
                    webView.measure(wSpec, hSpec)
                    webView.layout(0, 0, renderW, renderH)

                    webView.loadDataWithBaseURL(
                        baseOriginUrl,
                        instrumentedHtml,
                        "text/html",
                        "utf-8",
                        null
                    )

                    withTimeoutOrNull(2_400L) { pageReady.await() }
                    // Give requestAnimationFrame + first paint time to draw
                    delay(480L)

                    // Run heavy CPU inspection (UI emoji scan) off Main on Dispatchers.Default
                    val emojiUiCount = withContext(Dispatchers.Default) {
                        AioAutonomousQualityEngine.detectUiEmojis(instrumentedHtml).size
                    }

                    // Trigger one clean layout pass & capture the thumbnail bitmap
                    val bitmap = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    webView.draw(canvas)

                    var isBlank = withContext(Dispatchers.Default) { isMostlyUniformBitmap(bitmap) }
                    if (isBlank) {
                        delay(400L)
                        bitmap.eraseColor(android.graphics.Color.parseColor("#060A14"))
                        webView.draw(canvas)
                        isBlank = withContext(Dispatchers.Default) { isMostlyUniformBitmap(bitmap) }
                    }

                    // Measure canvas height & overflow telemetry on current viewport
                    val wideMetrics = evalDomMetrics(webView)

                    // Real-time multi-control playtest (start button + input loop + secondary menus/toggles)
                    val probeResult = if (!isBlank || isWebGlScene || wideMetrics.domTextLength >= 8) {
                        exercisePrimaryInteraction(webView, bitmap, renderW, renderH, isWebGlScene)
                    } else {
                        InteractionProbeResult(summary = "Skipped playtest (blank initial frame)")
                    }

                    // Also quick-measure narrow 360px portrait overflow when creation is not landscape-locked
                    var narrowOverflow = 0
                    if (!isLandscapeHint) {
                        val nwSpec = View.MeasureSpec.makeMeasureSpec(NARROW_CHECK_WIDTH_PX, View.MeasureSpec.EXACTLY)
                        val nhSpec = View.MeasureSpec.makeMeasureSpec(NARROW_CHECK_HEIGHT_PX, View.MeasureSpec.EXACTLY)
                        webView.measure(nwSpec, nhSpec)
                        webView.layout(0, 0, NARROW_CHECK_WIDTH_PX, NARROW_CHECK_HEIGHT_PX)
                        delay(110L)
                        narrowOverflow = evalDomMetrics(webView).overflowDeltaPx
                    }

                    val maxOverflow = maxOf(wideMetrics.overflowDeltaPx, narrowOverflow)

                    // Compress & save thumbnail off Main thread (only overwrite if non-blank or no prior thumb exists)
                    val thumbTarget = CreationThumbnailStore.thumbFile(context, contentHash)
                    val pngBytes = withContext(Dispatchers.IO) {
                        val bos = ByteArrayOutputStream()
                        val scaled = Bitmap.createScaledBitmap(bitmap, 640, 480, true)
                        scaled.compress(Bitmap.CompressFormat.PNG, 90, bos)
                        val bytes = bos.toByteArray()
                        if (!isBlank || !thumbTarget.exists() || thumbTarget.length() <= 512L) {
                            runCatching {
                                FileOutputStream(thumbTarget).use { it.write(bytes) }
                            }
                        }
                        if (scaled !== bitmap) scaled.recycle()
                        bitmap.recycle()
                        bytes
                    }

                    if (thumbTarget.exists() && thumbTarget.length() > 512L && !isBlank) {
                        CreationThumbnailStore.notifyThumbnailUpdated(contentHash)
                    }

                    // Software offscreen WebView cannot composite hardware WebGL textures, so avoid false blank flags on WebGL scenes with HUD/canvas
                    val lowerHtml = compiledHtml.lowercase()
                    val hasDrawnCanvasOrSvg = Regex("<(canvas|svg)\\b", RegexOption.IGNORE_CASE).containsMatchIn(compiledHtml)
                    val hasStyledLayout = Regex("<style\\b|\\bstyle\\s*=|stylesheet", RegexOption.IGNORE_CASE).containsMatchIn(compiledHtml)
                    val hasExplicitPlaceholder = lowerHtml.contains("clean architecture dusk workspace ready") ||
                        lowerHtml.contains("placeholder preview") ||
                        (!hasDrawnCanvasOrSvg && Regex("""\bscore\s*:\s*0\b""", RegexOption.IGNORE_CASE).containsMatchIn(compiledHtml) && wideMetrics.domTextLength < 160)
                    val unstyledMinimalText = (!hasDrawnCanvasOrSvg && !hasStyledLayout && wideMetrics.domTextLength < 120) || hasExplicitPlaceholder
                    val effectiveBlank = (isBlank && wideMetrics.domTextLength < 12 && !(isWebGlScene && !wideMetrics.hasCollapsedCanvas)) || unstyledMinimalText

                    CreationInspectionReport(
                        contentHash = contentHash,
                        thumbFile = thumbTarget.takeIf { it.exists() && it.length() > 512L },
                        screenshotPngBytes = pngBytes,
                        runtimeErrors = errors.toList(),
                        isBlankScreen = effectiveBlank,
                        hasHorizontalOverflow = maxOverflow > 8,
                        overflowDeltaPx = maxOverflow,
                        hasCollapsedCanvas = wideMetrics.hasCollapsedCanvas,
                        minCanvasHeightPx = wideMetrics.minCanvasHeightPx,
                        domTextLength = wideMetrics.domTextLength,
                        interactionTested = probeResult.tested,
                        interactionResponsive = probeResult.responsive,
                        testedControlLabel = probeResult.controlLabel,
                        screensVerified = probeResult.screensVerified,
                        controlsTested = probeResult.controlsTested,
                        emojiUiCount = if (emojiRequested) 0 else emojiUiCount,
                        playtestSummary = if (unstyledMinimalText) "This preview looks unfinished (placeholder or unstyled content with no working view)" else probeResult.summary,
                        hasTopHudOverlap = wideMetrics.hasTopHudOverlap,
                        overlapDescription = wideMetrics.overlapDescription,
                        brokenImagesCount = wideMetrics.brokenImagesCount,
                        smallTargetsCount = wideMetrics.smallTargetsCount,
                        mojibakeCount = if (compiledHtml.contains('\uFFFD') || compiledHtml.contains("&#65533;")) 1 else 0,
                        missingExternalDependencies = missingDeps.toList(),
                        webglSkippedSoftwareLayer = isWebGlScene
                    )
                } catch (_: Throwable) {
                    null
                } finally {
                    runCatching {
                        webView?.stopLoading()
                        webView?.loadUrl("about:blank")
                        webView?.destroy()
                    }
                }
            }
        }
    }

    private data class DomMetrics(
        val overflowDeltaPx: Int = 0,
        val hasCollapsedCanvas: Boolean = false,
        val minCanvasHeightPx: Int = 0,
        val domTextLength: Int = 0,
        val hasTopHudOverlap: Boolean = false,
        val overlapDescription: String = "",
        val brokenImagesCount: Int = 0,
        val smallTargetsCount: Int = 0
    )

    private data class InteractionProbeResult(
        val tested: Boolean = false,
        val responsive: Boolean = true,
        val controlLabel: String = "",
        val screensVerified: Int = 1,
        val controlsTested: Int = 0,
        val summary: String = ""
    )

    private suspend fun evalJsString(webView: WebView, script: String, timeoutMs: Long = 700L): String? {
        val deferred = CompletableDeferred<String?>()
        webView.evaluateJavascript(script) { value ->
            if (!deferred.isCompleted) deferred.complete(value)
        }
        val raw = withTimeoutOrNull(timeoutMs) { deferred.await() } ?: return null
        return raw.trim().let { s ->
            if (s.startsWith("\"") && s.endsWith("\"") && s.length >= 2) {
                s.substring(1, s.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
            } else s
        }
    }

    private suspend fun exercisePrimaryInteraction(
        webView: WebView,
        beforeBitmap: Bitmap,
        renderW: Int,
        renderH: Int,
        isWebGlScene: Boolean = false
    ): InteractionProbeResult {
        val triggerScript = """
            (function(){
              try {
                function domSig() {
                  var html = document.body ? document.body.innerHTML : '';
                  var txt = document.body ? document.body.innerText : '';
                  var inputs = document.querySelectorAll('input,select,textarea');
                  var vals = [];
                  for (var i = 0; i < inputs.length && i < 8; i++) vals.push(inputs[i].value || '');
                  var act = document.activeElement ? document.activeElement.tagName : '';
                  return txt.length + '|' + html.length + '|' + html.slice(0, 600) + '|' + vals.join(',') + '|' + act;
                }
                var selectors = ['[data-aio-start]', '#startBtn', '#playBtn', 'button.primary', 'button', '[role="button"]', 'input[type="button"]', 'input[type="submit"]', 'canvas'];
                var target = null;
                var label = '';
                for (var s = 0; s < selectors.length; s++) {
                  var el = document.querySelector(selectors[s]);
                  if (el) {
                    var r = el.getBoundingClientRect();
                    if (r.width >= 12 && r.height >= 12) {
                      target = el;
                      label = (el.innerText || el.getAttribute('aria-label') || el.id || el.tagName || '').trim().slice(0, 40);
                      break;
                    }
                  }
                }
                if (!target) {
                  return JSON.stringify({ tested: false, sigBefore: '', label: '' });
                }
                window.__aioTestedEl = target;
                var sigBefore = domSig();
                try { target.focus && target.focus(); } catch(_) {}
                try { target.click && target.click(); } catch(_) {}
                try {
                  var rect = target.getBoundingClientRect();
                  var cx = Math.round(rect.left + rect.width / 2);
                  var cy = Math.round(rect.top + rect.height / 2);
                  target.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, clientX: cx, clientY: cy }));
                  target.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, clientX: cx, clientY: cy }));
                  window.dispatchEvent(new KeyboardEvent('keydown', { key: ' ', code: 'Space', bubbles: true }));
                  window.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', code: 'ArrowRight', bubbles: true }));
                } catch(_) {}
                window.__aioBeforeSig = sigBefore;
                return JSON.stringify({ tested: true, sigBefore: sigBefore, label: label });
              } catch(e) {
                return JSON.stringify({ tested: false, sigBefore: '', label: '' });
              }
            })();
        """.trimIndent()

        val initRaw = evalJsString(webView, triggerScript) ?: return InteractionProbeResult()
        val initObj = runCatching { JSONObject(initRaw) }.getOrNull() ?: return InteractionProbeResult()
        val tested = initObj.optBoolean("tested", false)
        if (!tested) return InteractionProbeResult(tested = false, responsive = true, summary = "Static presentation verified")
        val sigBefore = initObj.optString("sigBefore", "")
        val label = initObj.optString("label", "")

        delay(220L)

        val checkScript = """
            (function(){
              try {
                var html = document.body ? document.body.innerHTML : '';
                var txt = document.body ? document.body.innerText : '';
                var inputs = document.querySelectorAll('input,select,textarea');
                var vals = [];
                for (var i = 0; i < inputs.length && i < 8; i++) vals.push(inputs[i].value || '');
                var act = document.activeElement ? document.activeElement.tagName : '';
                return txt.length + '|' + html.length + '|' + html.slice(0, 600) + '|' + vals.join(',') + '|' + act;
              } catch(e) { return ''; }
            })();
        """.trimIndent()
        val sigAfter = evalJsString(webView, checkScript).orEmpty()
        val domChanged = sigBefore.isNotBlank() && sigAfter.isNotBlank() && sigBefore != sigAfter

        val visualChanged = if (!domChanged && !isWebGlScene) {
            runCatching {
                val postBmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                val c = Canvas(postBmp)
                webView.draw(c)
                val changed = withContext(Dispatchers.Default) { hasMeaningfulPixelDiff(beforeBitmap, postBmp) }
                postBmp.recycle()
                changed
            }.getOrDefault(true)
        } else true

        var screensVerified = if (domChanged || visualChanged) 2 else 1
        var controlsTested = 1

        // Stage 2: Exercise up to two distinct secondary controls / menus / sliders if visible
        val secondaryScript = """
            (function(){
              try {
                var btns = document.querySelectorAll('button, [role="button"], .tab, .nav-btn, input[type="range"]');
                var clicked = 0;
                var before = (document.body.innerText.length) + '|' + (document.body.innerHTML.slice(0, 600));
                for (var i = 0; i < btns.length && i < 16 && clicked < 2; i++) {
                  var b = btns[i];
                  if (b === window.__aioTestedEl) continue;
                  var r = b.getBoundingClientRect();
                  var st = window.getComputedStyle(b);
                  if (r.width >= 16 && r.height >= 16 && st.display !== 'none' && st.visibility !== 'hidden' && st.opacity !== '0') {
                    if (b.tagName === 'INPUT') {
                      b.dispatchEvent(new Event('input', { bubbles: true }));
                      b.dispatchEvent(new Event('change', { bubbles: true }));
                    } else {
                      b.click();
                    }
                    clicked++;
                  }
                }
                return clicked > 0 ? (clicked + '::' + before) : '';
              } catch(e) { return ''; }
            })();
        """.trimIndent()
        val secRaw = evalJsString(webView, secondaryScript).orEmpty()
        if (secRaw.contains("::")) {
            val countAdded = secRaw.substringBefore("::").toIntOrNull() ?: 1
            val secBefore = secRaw.substringAfter("::")
            controlsTested += countAdded
            delay(140L)
            val secAfter = evalJsString(webView, checkScript).orEmpty()
            if (secAfter.isNotBlank() && !secAfter.startsWith(secBefore.substringBefore('|') + "|")) {
                screensVerified++
            }
        }

        val responsive = domChanged || visualChanged || isWebGlScene
        val summary = "$controlsTested controls tested · $screensVerified screen state(s) verified"
        return InteractionProbeResult(
            tested = true,
            responsive = responsive,
            controlLabel = label,
            screensVerified = screensVerified,
            controlsTested = controlsTested,
            summary = summary
        )
    }

    private fun hasMeaningfulPixelDiff(a: Bitmap, b: Bitmap): Boolean {
        if (a.width != b.width || a.height != b.height || a.width < 16 || a.height < 16) return false
        var changed = 0
        val cols = 16
        val rows = 10
        for (ry in 1 until rows) {
            val y = (a.height * ry) / rows
            for (cx in 1 until cols) {
                val x = (a.width * cx) / cols
                val pa = a.getPixel(x, y)
                val pb = b.getPixel(x, y)
                val diff = abs(((pa shr 16) and 0xFF) - ((pb shr 16) and 0xFF)) +
                    abs(((pa shr 8) and 0xFF) - ((pb shr 8) and 0xFF)) +
                    abs((pa and 0xFF) - (pb and 0xFF))
                if (diff > 18) changed++
            }
        }
        return changed >= 2
    }

    private suspend fun evalDomMetrics(webView: WebView): DomMetrics {
        val deferred = CompletableDeferred<String?>()
        val script = """
            (function(){
              try {
                var vw = Math.max(window.innerWidth || 0, document.documentElement ? document.documentElement.clientWidth : 0, 1);
                var sw = Math.max(
                  document.documentElement ? document.documentElement.scrollWidth : 0,
                  document.body ? document.body.scrollWidth : 0
                );
                var overflow = Math.max(0, Math.round(sw - vw));
                var canvases = document.querySelectorAll('canvas');
                var collapsed = false;
                var minH = 9999;
                for (var i = 0; i < canvases.length; i++) {
                  var r = canvases[i].getBoundingClientRect();
                  if (r.width >= vw * 0.45) {
                    var h = Math.round(r.height);
                    if (h < minH) minH = h;
                    if (h > 0 && h <= 155) collapsed = true;
                  }
                }
                if (minH === 9999) minH = 0;
                var txt = (document.body && document.body.innerText) ? document.body.innerText.trim().length : 0;
                var overlap = false;
                var overlapDesc = '';
                var btns = document.querySelectorAll('button, [role="button"]');
                for (var bi = 0; bi < btns.length && bi < 12; bi++) {
                  var r1 = btns[bi].getBoundingClientRect();
                  var s1 = window.getComputedStyle(btns[bi]);
                  if (r1.width < 12 || r1.height < 12 || s1.display === 'none' || s1.visibility === 'hidden' || s1.opacity === '0') continue;
                  for (var bj = bi + 1; bj < btns.length && bj < 12; bj++) {
                    var r2 = btns[bj].getBoundingClientRect();
                    var s2 = window.getComputedStyle(btns[bj]);
                    if (r2.width < 12 || r2.height < 12 || s2.display === 'none' || s2.visibility === 'hidden' || s2.opacity === '0') continue;
                    var ix = Math.max(0, Math.min(r1.right, r2.right) - Math.max(r1.left, r2.left));
                    var iy = Math.max(0, Math.min(r1.bottom, r2.bottom) - Math.max(r1.top, r2.top));
                    if (ix * iy > 64) {
                      overlap = true;
                      overlapDesc = 'Interactive controls overlap each other (' + Math.round(ix) + 'x' + Math.round(iy) + 'px).';
                      break;
                    }
                  }
                  if (overlap) break;
                }
                var imgs = document.querySelectorAll('img');
                var brokenImages = 0;
                for (var ii = 0; ii < imgs.length; ii++) {
                  var im = imgs[ii];
                  if (im.complete && im.naturalWidth === 0 && (im.src || im.getAttribute('src'))) {
                    brokenImages++;
                  }
                }
                var smallTargets = 0;
                for (var si = 0; si < btns.length && si < 16; si++) {
                  var sb = btns[si];
                  var sbs = window.getComputedStyle(sb);
                  if (sbs.display !== 'none' && sbs.visibility !== 'hidden' && sbs.opacity !== '0') {
                    var sbr = sb.getBoundingClientRect();
                    if (sbr.width > 0 && sbr.height > 0 && (sbr.width < 44 || sbr.height < 44)) {
                      smallTargets++;
                    }
                  }
                }
                return JSON.stringify({ overflow: overflow, collapsed: collapsed, minH: minH, txt: txt, overlap: overlap, overlapDesc: overlapDesc, brokenImages: brokenImages, smallTargets: smallTargets });
              } catch(e) {
                return JSON.stringify({ overflow: 0, collapsed: false, minH: 0, txt: 0, overlap: false, overlapDesc: '', brokenImages: 0, smallTargets: 0 });
              }
            })();
        """.trimIndent()
        webView.evaluateJavascript(script) { value ->
            if (!deferred.isCompleted) deferred.complete(value)
        }
        val raw = withTimeoutOrNull(700L) { deferred.await() } ?: return DomMetrics()
        val unquoted = raw.trim().let { s ->
            if (s.startsWith("\"") && s.endsWith("\"") && s.length >= 2) {
                s.substring(1, s.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
            } else s
        }
        return runCatching {
            val obj = JSONObject(unquoted)
            DomMetrics(
                overflowDeltaPx = obj.optInt("overflow", 0),
                hasCollapsedCanvas = obj.optBoolean("collapsed", false),
                minCanvasHeightPx = obj.optInt("minH", 0),
                domTextLength = obj.optInt("txt", 0),
                hasTopHudOverlap = obj.optBoolean("overlap", false),
                overlapDescription = obj.optString("overlapDesc", ""),
                brokenImagesCount = obj.optInt("brokenImages", 0),
                smallTargetsCount = obj.optInt("smallTargets", 0)
            )
        }.getOrElse { DomMetrics() }
    }

    private fun injectHeadProbe(html: String, viewportW: Int, viewportH: Int): String {
        val probe = """
            <script data-aio-runtime="probe">
            (function(){
              var r = document.documentElement;
              if (r) {
                r.style.setProperty('--aio-vw', '${viewportW}px');
                r.style.setProperty('--aio-vh', '${viewportH}px');
                r.style.setProperty('--aio-dpr', '1');
                r.style.setProperty('--aio-safe-top', '0px');
                r.style.setProperty('--aio-safe-bottom', '0px');
              }
              window.AIO = window.AIO || {
                haptic: function(){},
                setOrientation: function(){},
                keepScreenOn: function(){},
                saveData: function(){ return true; },
                loadData: function(k, fb){ return fb !== undefined ? fb : ''; },
                loadJson: function(k, fb){ return fb; },
                removeData: function(){ return true; },
                listKeys: function(){ return []; },
                db: {
                  list: function(){ return []; },
                  get: function(){ return null; },
                  upsert: function(col, rec){ return rec || {}; },
                  remove: function(){ return true; },
                  replaceAll: function(){ return true; },
                  clear: function(){ return true; }
                },
                print: function(){ return true; },
                getViewport: function(){ return { width: $viewportW, height: $viewportH, dpr: 1, orientation: '${if (viewportW >= viewportH) "landscape" else "portrait"}', safeTop: 0, safeBottom: 0 }; },
                toast: function(){},
                share: function(){ return true; },
                close: function(){},
                clipboard: {
                  copy: function(){ return true; },
                  read: function(){ return ''; }
                },
                notify: function(){ return true; },
                requestPermission: function(){ return Promise.resolve(true); },
                pickImage: function(){ return Promise.resolve(null); },
                device: {
                  getBattery: function(){ return { level: 100, charging: true }; },
                  getNetwork: function(){ return { connected: true, type: 'wifi' }; },
                  getInfo: function(){ return { model: 'AIO', sdk: 34 }; },
                  speak: function(){ return true; },
                  stopSpeaking: function(){}
                },
                sensors: {
                  startAccelerometer: function(){ return false; },
                  stopAccelerometer: function(){},
                  onAccelerometer: function(){},
                  startGyroscope: function(){ return false; },
                  stopGyroscope: function(){},
                  onGyroscope: function(){}
                },
                storage: {
                  read: function(k, fb){ return fb !== undefined ? fb : ''; },
                  write: function(){ return true; },
                  remove: function(){ return true; },
                  keys: function(){ return []; }
                },
                files: {
                  open: function(){ return Promise.resolve(null); },
                  save: function(){ return Promise.resolve({ saved: false }); }
                },
                apps: {
                  launch: function(){ return false; },
                  openUrl: function(){ return false; },
                  share: function(){ return true; }
                },
                media: {
                  requestPermission: function(){ return Promise.resolve(true); },
                  hasPermission: function(){ return true; },
                  listAudio: function(){ return Promise.resolve({ items: [] }); },
                  listFolders: function(){ return Promise.resolve({ folders: [] }); },
                  getArtworkUrl: function(){ return ''; },
                  getStreamUrl: function(){ return ''; }
                }
              };
              window.addEventListener('error', function(e){
                if (window.__aioInspectPort && window.__aioInspectPort.postMessage && e) {
                  var msg = (e.message || 'Error') + (e.lineno ? ' (L' + e.lineno + ')' : '');
                  window.__aioInspectPort.postMessage(msg);
                }
              });
              window.addEventListener('unhandledrejection', function(e){
                if (window.__aioInspectPort && window.__aioInspectPort.postMessage && e) {
                  var reason = e.reason ? (e.reason.message || String(e.reason)) : 'Unhandled promise rejection';
                  window.__aioInspectPort.postMessage('Promise: ' + reason);
                }
              });
            })();
            </script>
        """.trimIndent()

        val headIdx = html.indexOf("<head>", ignoreCase = true)
        if (headIdx >= 0) {
            return html.substring(0, headIdx + 6) + "\n" + probe + "\n" + html.substring(headIdx + 6)
        }
        val htmlIdx = html.indexOf("<html", ignoreCase = true)
        if (htmlIdx >= 0) {
            val closeBracket = html.indexOf('>', htmlIdx)
            if (closeBracket > 0) {
                return html.substring(0, closeBracket + 1) + "\n<head>$probe</head>\n" + html.substring(closeBracket + 1)
            }
        }
        return probe + "\n" + html
    }

    /** Samples an 18x12 pixel grid to detect solid single-color / blank rendered frames. */
    fun isMostlyUniformBitmap(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 16 || h < 16) return true
        val ref = bitmap.getPixel(w / 2, h / 2)
        val rr = (ref shr 16) and 0xFF
        val rg = (ref shr 8) and 0xFF
        val rb = ref and 0xFF
        var distinctCount = 0
        var total = 0
        val cols = 18
        val rows = 12
        for (ry in 1 until rows) {
            val y = (h * ry) / rows
            for (cx in 1 until cols) {
                val x = (w * cx) / cols
                val p = bitmap.getPixel(x, y)
                val dr = abs(((p shr 16) and 0xFF) - rr)
                val dg = abs(((p shr 8) and 0xFF) - rg)
                val db = abs((p and 0xFF) - rb)
                if (dr + dg + db > 28) distinctCount++
                total++
            }
        }
        return total == 0 || (distinctCount.toFloat() / total.toFloat()) < 0.045f
    }
}
