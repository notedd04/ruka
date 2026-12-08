package com.example.engine

enum class ArkCategory(val label: String) {
    GAME("Arcade Game"),
    OPEN_WORLD("Open World"),
    VISUAL_NOVEL("Interactive Story"),
    MINI_APP("Micro-App"),
    MOTION_GRAPHIC("Motion Art"),
    GEOMETRY("Geometry Sketch"),
    MUSIC_PLAYER("Music & Audio Player"),
    AI_PLAYGROUND("AI & Neural Playground"),
    UTILITY_DASHBOARD("Utility Dashboard"),
    PRODUCTION_APP("Full Production App"),
    DOCUMENT("Document"),
    PRESENTATION("Presentation"),
    WEBSITE("Website"),
    DATA_VISUAL("Data Visual"),
    DIAGRAM("Diagram"),
    QUIZ_FORM("Quiz & Form"),
    SIMULATION("Simulation")
}

data class ArkProject(
    val id: String = "ark_${System.currentTimeMillis()}",
    val title: String,
    val description: String,
    val category: ArkCategory,
    val htmlContent: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val qualityNotes: List<String> = emptyList(),
    /** Kotlin/Java blocks from an AIO Script file, keyed by file name; exported, never run on-device. */
    val nativeFiles: Map<String, String> = emptyMap(),
    /** Ready-to-send request asking the model to fix this creation; null when nothing is broken. */
    val repairPrompt: String? = null,
    /** How this creation grades against what a shipped product of its kind has; null if not graded. */
    val studioBar: StudioBarReport? = null
)

object ArkEngineBuilder {

    const val ARK_ORIGIN_BASE_URL = "https://aio.ark.local/"

    private const val ARK_CORE_SHIM = """
        <script>
        (function() {
          try {
            var testKey = '__aio_ark_ls__';
            window.localStorage.setItem(testKey, '1');
            window.localStorage.removeItem(testKey);
          } catch (err) {
            var memStore = {};
            var fallback = {
              getItem: function(k) { return Object.prototype.hasOwnProperty.call(memStore, k) ? memStore[k] : null; },
              setItem: function(k, v) { memStore[String(k)] = String(v); },
              removeItem: function(k) { delete memStore[String(k)]; },
              clear: function() { memStore = {}; },
              key: function(i) { return Object.keys(memStore)[i] || null; },
              get length() { return Object.keys(memStore).length; }
            };
            try { Object.defineProperty(window, 'localStorage', { value: fallback, configurable: true }); } catch (_) {}
            try { Object.defineProperty(window, 'sessionStorage', { value: fallback, configurable: true }); } catch (_) {}
          }
          window.__aioStickX = 0;
          window.__aioStickY = 0;
          window.__aioSetAnalogStick = function(x, y) {
            window.__aioStickX = Math.max(-1, Math.min(1, Number(x) || 0));
            window.__aioStickY = Math.max(-1, Math.min(1, Number(y) || 0));
            if (window.__aioInputRef) {
              window.__aioInputRef.stickX = window.__aioStickX;
              window.__aioInputRef.stickY = window.__aioStickY;
            }
            try { window.dispatchEvent(new Event('aio-stick')); } catch (_) {}
          };
          window.__aioDispatchKey = function(type, key, code, keyCode) {
            try {
              var ev = new KeyboardEvent(type, {
                key: key,
                code: code,
                keyCode: keyCode,
                which: keyCode,
                bubbles: true,
                cancelable: true
              });
              window.dispatchEvent(ev);
              document.dispatchEvent(ev);
              if (document.activeElement) document.activeElement.dispatchEvent(ev);
            } catch (_) {}
          };
          window.addEventListener('error', function(e) {
            console.error('[AIO Runtime] ' + (e.message || 'Script error') + ' (L' + (e.lineno || 0) + ')');
          });
          window.addEventListener('unhandledrejection', function(e) {
            var reason = e.reason ? (e.reason.message || String(e.reason)) : 'Promise rejected';
            console.error('[AIO Async] ' + reason);
          });
          var lastBootW = window.innerWidth || 0;
          var lastBootH = window.innerHeight || 0;
          var healingLayout = false;
          function getRealViewport() {
            var nv = window.__AIO_VIEWPORT__;
            var vw = (nv && nv.width > 0) ? nv.width : (window.innerWidth || (document.documentElement ? document.documentElement.clientWidth : 0) || 0);
            var vh = (nv && nv.height > 0) ? nv.height : (window.innerHeight || (document.documentElement ? document.documentElement.clientHeight : 0) || 0);
            return { w: vw, h: vh };
          }
          function syncViewportVars() {
            var vp = getRealViewport();
            try {
              var de = document.documentElement;
              if (vp.w > 0 && vp.h > 0 && de && de.style && typeof de.style.setProperty === 'function') {
                de.style.setProperty('--aio-vw', vp.w + 'px');
                de.style.setProperty('--aio-vh', vp.h + 'px');
                de.style.setProperty('--aio-dpr', String(window.devicePixelRatio || 1));
              }
            } catch (_) {}
            return vp;
          }
          function healLayout() {
            if (healingLayout || !document.body || !document.documentElement) return;
            healingLayout = true;
            try {
              var vp = syncViewportVars();
              var vw = vp.w;
              var vh = vp.h;
              if (vw < 120 || vh < 120) return;

              // Reset any prior auto-fit zoom before re-measuring (e.g. after rotation)
              if (document.body.dataset && document.body.dataset.aioZoomed === '1') {
                document.body.style.zoom = '';
                document.body.dataset.aioZoomed = '';
              }

              // 1. Heal collapsed fullscreen canvas stages (e.g. HTML5 default 150px height when parent used min-height:100%)
              var hasDocFlow = document.querySelectorAll('article, form').length > 0 || document.querySelectorAll('section').length >= 3;
              var canvases = document.getElementsByTagName('canvas');
              if (!hasDocFlow && canvases.length > 0 && canvases.length <= 3) {
                var primary = null;
                var bestArea = 0;
                for (var ci = 0; ci < canvases.length; ci++) {
                  var cr = canvases[ci].getBoundingClientRect();
                  var area = cr.width * cr.height;
                  if (cr.width >= vw * 0.55 && area >= bestArea) {
                    bestArea = area;
                    primary = canvases[ci];
                  }
                }
                if (primary) {
                  var pr = primary.getBoundingClientRect();
                  var bodyH = Math.max(document.body.getBoundingClientRect().height, document.body.scrollHeight || 0);
                  var collapsedBody = bodyH > 0 && bodyH < vh * 0.62;
                  var collapsedCanvas = pr.height > 0 && pr.height <= Math.min(260, vh * 0.44);
                  if (collapsedBody && collapsedCanvas) {
                    document.documentElement.style.height = vh + 'px';
                    document.body.style.height = vh + 'px';
                    document.body.style.minHeight = vh + 'px';
                    document.body.style.margin = '0';
                    document.body.style.overflow = 'hidden';
                    var node = primary.parentElement;
                    var hops = 0;
                    while (node && node !== document.body && hops < 6) {
                      var nr = node.getBoundingClientRect();
                      var ns = window.getComputedStyle(node);
                      if (nr.height < vh * 0.65 && ns.position !== 'fixed') {
                        var parentStyle = node.parentElement ? window.getComputedStyle(node.parentElement) : null;
                        if (parentStyle && parentStyle.display.indexOf('flex') >= 0 && parentStyle.flexDirection.indexOf('column') >= 0) {
                          node.style.flex = '1 1 auto';
                          node.style.minHeight = '0';
                        } else {
                          node.style.height = '100%';
                        }
                        node.style.width = '100%';
                      }
                      node = node.parentElement;
                      hops++;
                    }
                    var pStyle = primary.parentElement ? window.getComputedStyle(primary.parentElement) : null;
                    if (pStyle && pStyle.display.indexOf('flex') >= 0 && pStyle.flexDirection.indexOf('column') >= 0) {
                      primary.style.flex = '1 1 auto';
                      primary.style.minHeight = '0';
                      primary.style.height = '100%';
                    } else {
                      primary.style.height = '100%';
                    }
                    primary.style.width = '100%';
                    primary.style.display = 'block';
                    try { window.dispatchEvent(new Event('resize')); } catch (_) {}
                  }
                }
              }

              // 2. Contain horizontal overflow on narrow mobile screens (e.g. fixed-width step sequencers / transport bars)
              var docOverflow = (document.documentElement.scrollWidth || 0) - vw;
              if (docOverflow > 4) {
                var all = document.body.querySelectorAll('div, section, main, header, nav, ul, table, fieldset');
                var limit = Math.min(all.length, 240);
                for (var i = 0; i < limit; i++) {
                  var el = all[i];
                  if (el.clientWidth > 0 && el.scrollWidth > el.clientWidth + 4 && el.getBoundingClientRect().right > vw + 2) {
                    var cs = window.getComputedStyle(el);
                    if (cs.position !== 'fixed' && cs.overflowX !== 'auto' && cs.overflowX !== 'scroll') {
                      el.style.maxWidth = '100%';
                      el.style.overflowX = 'auto';
                      el.style.webkitOverflowScrolling = 'touch';
                    }
                  }
                }
                // Fix pill/button labels overflowing their own pill border
                var btns = document.body.querySelectorAll('button, [role="button"], .pill, .chip');
                var bLimit = Math.min(btns.length, 160);
                for (var bi = 0; bi < bLimit; bi++) {
                  var b = btns[bi];
                  if (b.clientWidth > 20 && b.scrollWidth > b.clientWidth + 3) {
                    b.style.flexShrink = '0';
                    b.style.whiteSpace = 'nowrap';
                    b.style.width = 'auto';
                  }
                }
                var remaining = (document.documentElement.scrollWidth || 0) - vw;
                if (remaining > 10) {
                  var sw = document.documentElement.scrollWidth;
                  var scale = Math.max(0.58, Math.min(1, (vw - 2) / sw));
                  if (scale < 0.985) {
                    document.body.style.zoom = scale.toFixed(4);
                    if (document.body.dataset) document.body.dataset.aioZoomed = '1';
                  }
                }
              }
            } catch (_) {
            } finally {
              healingLayout = false;
            }
          }
          window.__aioHealLayout = healLayout;
          function notifyViewportIfChanged() {
            var vp = syncViewportVars();
            var nw = vp.w;
            var nh = vp.h;
            if (nw > 0 && nh > 0 && (nw !== lastBootW || nh !== lastBootH)) {
              lastBootW = nw;
              lastBootH = nh;
              try { window.dispatchEvent(new Event('resize')); } catch (_) {}
            }
            healLayout();
          }
          if (typeof ResizeObserver !== 'undefined') {
            try {
              var ro = new ResizeObserver(notifyViewportIfChanged);
              if (document.documentElement) ro.observe(document.documentElement);
            } catch (_) {}
          }
          if (typeof requestAnimationFrame === 'function') {
            requestAnimationFrame(function() {
              notifyViewportIfChanged();
              requestAnimationFrame(notifyViewportIfChanged);
            });
          }
          window.addEventListener('DOMContentLoaded', function() {
            notifyViewportIfChanged();
            setTimeout(healLayout, 80);
          });
          window.addEventListener('load', function() {
            notifyViewportIfChanged();
            setTimeout(healLayout, 140);
            setTimeout(healLayout, 480);
          });
          window.addEventListener('orientationchange', function() {
            setTimeout(notifyViewportIfChanged, 120);
            setTimeout(healLayout, 360);
          });
          // Track and auto-resume any Web Audio context on first user gesture inside Android WebView
          try {
            var trackedCtxs = [];
            var OrigAC = window.AudioContext || window.webkitAudioContext;
            if (OrigAC && !OrigAC.__aioWrapped) {
              var WrappedAC = function() {
                var instance = new OrigAC();
                trackedCtxs.push(instance);
                return instance;
              };
              WrappedAC.prototype = OrigAC.prototype;
              WrappedAC.__aioWrapped = true;
              if (window.AudioContext) window.AudioContext = WrappedAC;
              if (window.webkitAudioContext) window.webkitAudioContext = WrappedAC;
              var unlockAudio = function() {
                for (var i = 0; i < trackedCtxs.length; i++) {
                  try { if (trackedCtxs[i] && trackedCtxs[i].state === 'suspended') trackedCtxs[i].resume(); } catch (_) {}
                }
              };
              window.addEventListener('pointerdown', unlockAudio, { passive: true });
              window.addEventListener('touchstart', unlockAudio, { passive: true });
              window.addEventListener('keydown', unlockAudio, { passive: true });
            }
          } catch (_) {}
        })();
        </script>
    """

    // Only bundle the legacy @aio/ Ark SDK shim when a creation explicitly imports or references it.
    internal fun usesLegacyArkSdk(source: String): Boolean =
        source.contains("@aio/") ||
            source.contains("ArkSDK") ||
            source.contains("__aioProjectModules") ||
            source.contains("__aioRequire")

    private fun runtimeShimFor(source: String, forceLegacySdk: Boolean = false): String =
        if (forceLegacySdk || usesLegacyArkSdk(source)) {
            "$ARK_CORE_SHIM\n<script>\n${ArkSdkCatalog.BUNDLED_ARK_SDK_JS}\n</script>"
        } else {
            ARK_CORE_SHIM
        }

    private const val ARK_TOUCH_RESET_STYLE = """
        <style data-aio-runtime="stage">
          *, *::before, *::after { box-sizing: border-box; }
          html, body {
            width: 100% !important;
            height: 100% !important;
            height: var(--aio-vh, 100dvh) !important;
            margin: 0 !important;
            padding: 0 !important;
            overflow: hidden !important;
            touch-action: none;
            -webkit-user-select: none;
            user-select: none;
            overscroll-behavior: none;
          }
          canvas { display: block; max-width: 100%; touch-action: none; }
        </style>
    """

    private const val ARK_RESPONSIVE_BASE_STYLE = """
        <style data-aio-runtime="responsive">
          *, *::before, *::after { box-sizing: border-box; }
          html { width: 100%; height: 100%; overflow-x: hidden; }
          body { width: 100%; max-width: 100vw; min-height: 100%; min-height: var(--aio-vh, 100dvh); overflow-x: hidden; }
          img, svg, video, canvas { max-width: 100%; }
        </style>
    """

    private fun shouldLockTouchScroll(fullHtml: String, category: ArkCategory): Boolean {
        if (category != ArkCategory.GAME && category != ArkCategory.OPEN_WORLD) return false
        val lower = fullHtml.lowercase()
        val hasScrollableDoc = lower.contains("<article") ||
            lower.contains("<form") ||
            Regex("""overflow-y\s*:\s*(?:auto|scroll)""").containsMatchIn(lower) ||
            Regex("""<section\b""").findAll(lower).count() >= 2
        return !hasScrollableDoc
    }

    /** Routes a kind string to a category. Blank or "auto" infers from [code]; unknown text becomes a micro-app. */
    fun parseCategory(raw: String, code: String = ""): ArkCategory {
        val key = raw.trim().lowercase()
        AioCreationCatalog.resolve(key)?.let { return it }
        return if (key.isBlank() || key == "auto") AioCreationCatalog.inferFromCode(code) else ArkCategory.MINI_APP
    }

    fun buildHtmlBundle(
        kindRaw: String,
        title: String,
        subtitle: String,
        rawCode: String,
        langHint: String = ""
    ): ArkProject {
        val cleanedInput = CreationLibraryHelper.stripNestedFence(rawCode)
        val directAio = AioFormat.isAioSource(cleanedInput)
        val envelope = if (!directAio) AioCreationCatalog.parseEnvelope(cleanedInput) else null
        val unwrappedCode = CreationLibraryHelper.stripNestedFence(envelope?.code ?: cleanedInput)
        val aio = if (AioFormat.isAioSource(unwrappedCode)) AioFormat.compile(unwrappedCode) else null
        val effectiveRaw = aio?.html ?: unwrappedCode
        val effectiveKind = aio?.kind ?: envelope?.kind ?: kindRaw
        val effectiveLang = if (aio != null) "html" else envelope?.lang ?: langHint
        val category = parseCategory(effectiveKind, effectiveRaw)
        val cleanTitle = (aio?.title ?: envelope?.title ?: title).trim().ifBlank { category.label }
        val cleanSubtitle = (aio?.subtitle ?: envelope?.subtitle ?: subtitle).trim().ifBlank { "${category.label} · AIO Create" }
        val trimmedCode = effectiveRaw.trim()
        val isHtmlDocOrMarkup = trimmedCode.contains("<html", ignoreCase = true) ||
            trimmedCode.contains("<!doctype", ignoreCase = true) ||
            looksLikeHtmlMarkup(trimmedCode)
        val isTs = aio == null && (
            effectiveLang.equals("ts", ignoreCase = true) ||
                effectiveLang.equals("typescript", ignoreCase = true) ||
                (!isHtmlDocOrMarkup && ArkAuditEngine.looksLikeTypeScriptOrSdk(trimmedCode))
            )
        if (isTs && trimmedCode.isNotBlank()) {
            return buildTypeScriptBundle(
                kindRaw = kindRaw,
                title = cleanTitle,
                subtitle = subtitle.trim().ifBlank { "TypeScript · AIO Create" },
                tsCode = trimmedCode
            )
        }
        val html = when {
            trimmedCode.isBlank() -> generateDefaultProject(category, cleanTitle).htmlContent
            trimmedCode.contains("<html", ignoreCase = true) ||
                trimmedCode.contains("<!doctype", ignoreCase = true) -> {
                ensureRuntimeInstrumented(trimmedCode, category)
            }
            looksLikeHtmlMarkup(trimmedCode) -> {
                wrapSnippetInArkShell(cleanTitle, trimmedCode, isPureJs = false, isGame = category == ArkCategory.GAME || category == ArkCategory.OPEN_WORLD)
            }
            else -> {
                wrapSnippetInArkShell(cleanTitle, trimmedCode, isPureJs = true, isGame = category == ArkCategory.GAME || category == ArkCategory.OPEN_WORLD)
            }
        }
        val htmlLint = if (aio == null && isHtmlDocOrMarkup && !trimmedCode.contains("__aioProjectModules")) {
            AioLint.checkHtml(trimmedCode)
        } else {
            emptyList()
        }
        val repairPrompt = when {
            aio != null -> aio.lint
                .takeIf { findings -> findings.any { it.severity == LintSeverity.ERROR } }
                ?.let { AioRepair.prompt(unwrappedCode, it) }
            htmlLint.any { it.severity == LintSeverity.ERROR } -> AioRepair.promptHtml(trimmedCode, htmlLint)
            else -> null
        }
        val lintNotes = aio?.diagnostics ?: htmlLint.filter { it.severity == LintSeverity.ERROR }.map { it.message }
        return ArkProject(
            title = cleanTitle,
            description = cleanSubtitle,
            category = category,
            htmlContent = html,
            qualityNotes = (lintNotes + AioCreationCatalog.qualityNotes(trimmedCode, category)).distinct().take(4),
            nativeFiles = aio?.natives?.associate { it.fileName to it.code } ?: emptyMap(),
            studioBar = if (trimmedCode.contains("<")) AioStudioBar.evaluate(trimmedCode, category) else null,
            repairPrompt = repairPrompt
        )
    }

    fun buildTypeScriptBundle(
        kindRaw: String = "game",
        title: String,
        subtitle: String = "TypeScript · AIO Create",
        tsCode: String
    ): ArkProject {
        val category = parseCategory(kindRaw)
        val cleanTitle = title.trim().ifBlank { "TypeScript Creation" }
        val cleanSubtitle = subtitle.trim().ifBlank { "TypeScript · AIO Create" }
        val audit = ArkAuditEngine.auditTypeScript(tsCode)
        val jsCode = audit.transpiledJsPreview
        val html = wrapSnippetInArkShell(
            title = cleanTitle,
            snippet = jsCode,
            isPureJs = true,
            isGame = category == ArkCategory.GAME || category == ArkCategory.OPEN_WORLD,
            forceLegacySdk = usesLegacyArkSdk(tsCode) || usesLegacyArkSdk(jsCode)
        )
        return ArkProject(
            title = cleanTitle,
            description = "$cleanSubtitle · ${if (audit.passed) "Verified" else "Audit Warning"}",
            category = category,
            htmlContent = html
        )
    }

    private fun looksLikeHtmlMarkup(code: String): Boolean {
        val lower = code.lowercase()
        return lower.contains("<canvas") ||
            lower.contains("<div") ||
            lower.contains("<body") ||
            lower.contains("<style") ||
            lower.contains("<script") ||
            lower.contains("<svg") ||
            lower.contains("<button") ||
            lower.contains("<main") ||
            lower.contains("<section") ||
            lower.contains("<p>") ||
            lower.contains("<h1")
    }

    /**
     * Guarantees any HTML/fragment loaded in standalone GameWindowActivity has full viewport-fit=cover,
     * safe localStorage fallback, ResizeObserver kick, and runtime instrumentation without double-wrapping.
     */
    fun ensurePlayableHtml(rawHtml: String): String {
        val trimmed = CreationLibraryHelper.stripNestedFence(rawHtml)
        if (trimmed.isBlank()) return ""
        val unwrapped = CreationLibraryHelper.stripNestedFence(AioCreationCatalog.parseEnvelope(trimmed)?.code ?: trimmed)
        val htmlCandidate = if (AioFormat.isAioSource(unwrapped)) {
            AioFormat.compile(unwrapped).html
        } else {
            unwrapped
        }
        val category = AioCreationCatalog.inferFromCode(htmlCandidate)
        return when {
            htmlCandidate.contains("<html", ignoreCase = true) ||
                htmlCandidate.contains("<!doctype", ignoreCase = true) -> {
                ensureRuntimeInstrumented(htmlCandidate, category)
            }
            looksLikeHtmlMarkup(htmlCandidate) -> {
                wrapSnippetInArkShell(
                    title = "App",
                    snippet = htmlCandidate,
                    isPureJs = false,
                    isGame = category == ArkCategory.GAME || category == ArkCategory.OPEN_WORLD
                )
            }
            else -> {
                wrapSnippetInArkShell(
                    title = "App",
                    snippet = htmlCandidate,
                    isPureJs = true,
                    isGame = true
                )
            }
        }
    }

    private fun ensureRuntimeInstrumented(fullHtml: String, category: ArkCategory): String {
        if (fullHtml.contains("__aioDispatchKey")) return fullHtml
        val layoutMeta = if (shouldLockTouchScroll(fullHtml, category)) {
            ARK_TOUCH_RESET_STYLE
        } else {
            ARK_RESPONSIVE_BASE_STYLE
        }
        val viewportMeta = if (!fullHtml.contains("name=\"viewport\"", ignoreCase = true) &&
            !fullHtml.contains("name='viewport'", ignoreCase = true)
        ) {
            """<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover">"""
        } else ""
        val shim = runtimeShimFor(fullHtml)
        val injection = "$viewportMeta\n$layoutMeta\n$shim"
        val headCloseIdx = fullHtml.indexOf("</head>", ignoreCase = true)
        if (headCloseIdx >= 0) {
            return fullHtml.substring(0, headCloseIdx) + "\n$injection\n" + fullHtml.substring(headCloseIdx)
        }
        val bodyOpenIdx = fullHtml.indexOf("<body", ignoreCase = true)
        if (bodyOpenIdx >= 0) {
            return fullHtml.substring(0, bodyOpenIdx) + "\n<head>$injection</head>\n" + fullHtml.substring(bodyOpenIdx)
        }
        return "$injection\n$fullHtml"
    }

    private fun wrapSnippetInArkShell(
        title: String,
        snippet: String,
        isPureJs: Boolean,
        isGame: Boolean,
        forceLegacySdk: Boolean = false
    ): String {
        val lockViewport = isPureJs || (isGame && shouldLockTouchScroll(snippet, ArkCategory.GAME))
        val touchCss = if (lockViewport) {
            "height: 100%; height: var(--aio-vh, 100dvh); overflow: hidden; display: flex; flex-direction: column; align-items: center; justify-content: center; touch-action: none; overscroll-behavior: none; user-select: none; -webkit-user-select: none;"
        } else {
            "min-height: 100%; min-height: var(--aio-vh, 100dvh); overflow-x: hidden; overflow-y: auto; padding: env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left);"
        }
        val bodyPayload = if (isPureJs) {
            """
            <canvas id="gameCanvas" width="360" height="400"></canvas>
            <script>
              window.canvas = document.getElementById('gameCanvas');
              window.ctx = window.canvas.getContext('2d');
              $snippet
            </script>
            """.trimIndent()
        } else {
            snippet
        }
        val shim = runtimeShimFor(snippet, forceLegacySdk = forceLegacySdk)
        return """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1.0, viewport-fit=cover">
            <title>$title</title>
            <style>
              * { box-sizing: border-box; }
              html, body {
                margin: 0;
                padding: 0;
                background: #0B0D12;
                color: #F1F5F9;
                font-family: -apple-system, BlinkMacSystemFont, sans-serif;
                width: 100%;
                $touchCss
              }
              canvas {
                background: #0E121B;
                max-width: 100vw;
                display: block;
                touch-action: none;
              }
              button {
                background: #2563EB;
                color: #fff;
                border: 1px solid #5B9BFF;
                border-radius: 999px;
                padding: 10px 18px;
                font-weight: 600;
                cursor: pointer;
              }
            </style>
            $shim
            </head>
            <body>
            $bodyPayload
            </body>
            </html>
        """.trimIndent()
    }

    fun generateDefaultProject(category: ArkCategory, title: String): ArkProject {
        val safeTitle = title.ifBlank { category.label }
        CreationTemplates.htmlFor(category, safeTitle)?.let { templated ->
            return ArkProject(
                title = safeTitle,
                description = AioCreationCatalog.kindFor(category)?.tagline ?: "${category.label} · AIO Create",
                category = category,
                htmlContent = templated
            )
        }
        val html = when (category) {
            ArkCategory.OPEN_WORLD -> ArkFlagshipTemplates.buildGrandMetroProject(safeTitle).htmlContent
            ArkCategory.GAME -> """
                <!DOCTYPE html>
                <html>
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
                <title>$safeTitle</title>
                <style>
                  * { box-sizing: border-box; touch-action: none; -webkit-user-select: none; user-select: none; }
                  html, body {
                    margin: 0;
                    padding: 0;
                    width: 100%;
                    height: 100%;
                    background: #070A12;
                    color: #F8FAFC;
                    font-family: -apple-system, BlinkMacSystemFont, sans-serif;
                    overflow: hidden;
                  }
                  .hud-bar {
                    position: fixed;
                    top: 10px;
                    left: 14px;
                    right: 14px;
                    z-index: 2;
                    display: flex;
                    justify-content: space-between;
                    align-items: center;
                    font-size: 12px;
                    font-weight: 700;
                    color: #9EC5FF;
                    letter-spacing: 0.5px;
                    pointer-events: none;
                    text-shadow: 0 2px 8px rgba(0, 0, 0, 0.75);
                  }
                  canvas {
                    background: radial-gradient(circle at 50% 25%, #121D33, #070A12 76%);
                    display: block;
                    width: 100vw;
                    height: 100vh;
                  }
                  .hint {
                    position: fixed;
                    bottom: 10px;
                    left: 0;
                    right: 0;
                    z-index: 2;
                    font-size: 11px;
                    color: rgba(148, 163, 184, 0.72);
                    text-align: center;
                    pointer-events: none;
                  }
                </style>
                $ARK_CORE_SHIM
                </head>
                <body>
                  <div class="hud-bar">
                    <span id="scoreLbl">SCORE 0</span>
                    <span id="bestLbl">BEST 0</span>
                    <span id="levelLbl">LVL 1</span>
                  </div>
                  <canvas id="gameCanvas" width="360" height="640"></canvas>
                  <div class="hint" id="hintLbl">Drag anywhere or use D-Pad · Tap / A to boost</div>
                  <script>
                    const canvas = document.getElementById('gameCanvas');
                    const ctx = canvas.getContext('2d', { alpha: false });
                    const scoreEl = document.getElementById('scoreLbl');
                    const bestEl = document.getElementById('bestLbl');
                    const levelEl = document.getElementById('levelLbl');
                    let lastScoreTxt = '';
                    let lastBestTxt = '';
                    let lastLevelTxt = '';
                    let stageW = 360;
                    let stageH = 640;
                    let dpr = Math.min(window.devicePixelRatio || 1, 1.5);
                    let score = 0;
                    let best = 0;
                    try { best = Number(localStorage.getItem('aio_ark_best_score') || '0') || 0; } catch (_) {}
                    let level = 1;
                    let paused = false;
                    let keys = { left: false, right: false, up: false };
                    let paddle = { x: 180, y: 520, w: 86, h: 12, speed: 420 };
                    let orb = { x: 180, y: 320, vx: 186, vy: -222, r: 9 };
                    let bricks = [];
                    let particles = [];
                    let pulse = 0;

                    function layoutBricks(preserveAlive) {
                      const prev = preserveAlive ? bricks.map((b) => b.alive) : [];
                      bricks = [];
                      const cols = Math.max(5, Math.min(9, Math.floor(stageW / 58)));
                      const rows = 3 + Math.min(3, level - 1);
                      const gap = Math.max(5, Math.round(stageW * 0.016));
                      const padX = Math.max(12, Math.round(stageW * 0.04));
                      const bw = (stageW - padX * 2 - gap * (cols - 1)) / cols;
                      const bh = Math.max(13, Math.min(22, Math.round(stageH * 0.028)));
                      const startY = Math.max(46, Math.round(stageH * 0.11));
                      let idx = 0;
                      for (let r = 0; r < rows; r++) {
                        for (let c = 0; c < cols; c++) {
                          bricks.push({
                            x: padX + c * (bw + gap),
                            y: startY + r * (bh + gap),
                            w: bw,
                            h: bh,
                            alive: preserveAlive && idx < prev.length ? prev[idx] : true,
                            hue: r === 0 ? '#9EC5FF' : (r === 1 ? '#5B9BFF' : '#38BDF8')
                          });
                          idx++;
                        }
                      }
                    }

                    function measureViewport() {
                      const rect = canvas.getBoundingClientRect ? canvas.getBoundingClientRect() : { width: 0, height: 0 };
                      const rawW = window.innerWidth || rect.width || (document.documentElement ? document.documentElement.clientWidth : 0) || 0;
                      const rawH = window.innerHeight || rect.height || (document.documentElement ? document.documentElement.clientHeight : 0) || 0;
                      return {
                        w: Math.max(240, Math.round(rawW || 360)),
                        h: Math.max(240, Math.round(rawH || 640))
                      };
                    }

                    function resizeStage(isInitial, forceDpr) {
                      const dim = measureViewport();
                      const w = dim.w;
                      const h = dim.h;
                      const nextDpr = forceDpr || Math.min(window.devicePixelRatio || 1, 1.5);
                      if (!isInitial && w === stageW && h === stageH && nextDpr === dpr) return;
                      const rx = stageW > 0 ? paddle.x / stageW : 0.5;
                      stageW = w;
                      stageH = h;
                      dpr = nextDpr;
                      canvas.width = Math.round(w * dpr);
                      canvas.height = Math.round(h * dpr);
                      canvas.style.width = w + 'px';
                      canvas.style.height = h + 'px';
                      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
                      paddle.w = Math.max(68, Math.min(130, Math.round(w * 0.24)));
                      paddle.h = Math.max(10, Math.min(15, Math.round(h * 0.018)));
                      paddle.y = Math.round(h * 0.80);
                      paddle.x = Math.max(paddle.w / 2, Math.min(w - paddle.w / 2, rx * w));
                      paddle.speed = Math.max(330, w * 1.12);
                      orb.r = Math.max(7, Math.min(12, Math.round(Math.min(w, h) * 0.024)));
                      if (isInitial) {
                        orb.x = w * 0.5;
                        orb.y = Math.round(h * 0.52);
                      } else {
                        orb.x = Math.max(orb.r, Math.min(w - orb.r, orb.x));
                        orb.y = Math.max(orb.r, Math.min(h - orb.r, orb.y));
                      }
                      layoutBricks(!isInitial && bricks.length > 0);
                    }

                    function initBricks() { layoutBricks(false); }
                    resizeStage(true);
                    window.addEventListener('resize', () => resizeStage(false));

                    function spawnBurst(x, y, col) {
                      for (let i = 0; i < 8; i++) {
                        if (particles.length >= 64) particles.shift();
                        const a = (Math.PI * 2 * i) / 8;
                        particles.push({ x, y, vx: Math.cos(a) * 145, vy: Math.sin(a) * 145, life: 1.0, col });
                      }
                    }

                    function movePaddleTo(clientX) {
                      const rect = canvas.getBoundingClientRect();
                      if (!rect || rect.width <= 0) return;
                      paddle.x = Math.max(paddle.w / 2, Math.min(stageW - paddle.w / 2, ((clientX - rect.left) / rect.width) * stageW));
                    }
                    canvas.addEventListener('touchstart', (e) => { e.preventDefault(); if (e.touches && e.touches.length) movePaddleTo(e.touches[0].clientX); }, { passive: false });
                    canvas.addEventListener('touchmove', (e) => { e.preventDefault(); if (e.touches && e.touches.length) movePaddleTo(e.touches[0].clientX); }, { passive: false });
                    canvas.addEventListener('pointermove', (e) => { if (e.buttons > 0 || e.pointerType === 'mouse') movePaddleTo(e.clientX); });

                    window.addEventListener('keydown', (e) => {
                      if (e.key === 'ArrowLeft' || e.key === 'a' || e.key === 'A') keys.left = true;
                      if (e.key === 'ArrowRight' || e.key === 'd' || e.key === 'D') keys.right = true;
                      if (e.key === 'ArrowUp' || e.key === 'w' || e.key === 'W') keys.up = true;
                      if (e.key === ' ') { orb.vy = Math.sign(orb.vy || -1) * Math.min(430, Math.abs(orb.vy) * 1.08); pulse = 1.0; }
                      if (e.key === 'Enter') { paused = !paused; updateHud(); }
                    });
                    window.addEventListener('keyup', (e) => {
                      if (e.key === 'ArrowLeft' || e.key === 'a' || e.key === 'A') keys.left = false;
                      if (e.key === 'ArrowRight' || e.key === 'd' || e.key === 'D') keys.right = false;
                      if (e.key === 'ArrowUp' || e.key === 'w' || e.key === 'W') keys.up = false;
                    });

                    function updateHud() {
                      if (score > best) {
                        best = score;
                        try { localStorage.setItem('aio_ark_best_score', String(best)); } catch (_) {}
                      }
                      const sTxt = 'SCORE ' + score;
                      const bTxt = 'BEST ' + best;
                      const lTxt = paused ? 'PAUSED' : ('LVL ' + level);
                      if (scoreEl && sTxt !== lastScoreTxt) { scoreEl.textContent = sTxt; lastScoreTxt = sTxt; }
                      if (bestEl && bTxt !== lastBestTxt) { bestEl.textContent = bTxt; lastBestTxt = bTxt; }
                      if (levelEl && lTxt !== lastLevelTxt) { levelEl.textContent = lTxt; lastLevelTxt = lTxt; }
                    }
                    updateHud();
                    let __fpsFrames = 0;
                    let __fpsLast = performance.now();
                    let __prevNow = __fpsLast;

                    function loop(nowArg) {
                      const now = typeof nowArg === 'number' ? nowArg : performance.now();
                      const dt = Math.max(0.001, Math.min(0.05, (now - __prevNow) / 1000 || 0.016));
                      __prevNow = now;
                      const curW = window.innerWidth || 0;
                      const curH = window.innerHeight || 0;
                      if (curW > 0 && curH > 0 && (Math.max(240, Math.round(curW)) !== stageW || Math.max(240, Math.round(curH)) !== stageH)) {
                        resizeStage(false);
                      }

                      if (!paused) {
                        let moveDir = (keys.right ? 1 : 0) - (keys.left ? 1 : 0);
                        const stickX = Number(window.__aioStickX || 0);
                        if (Math.abs(stickX) > 0.08) moveDir = stickX;
                        if (moveDir !== 0) paddle.x += moveDir * paddle.speed * dt;
                        paddle.x = Math.max(paddle.w / 2, Math.min(stageW - paddle.w / 2, paddle.x));

                        orb.x += orb.vx * dt;
                        orb.y += orb.vy * dt;
                        if (orb.x < orb.r) { orb.x = orb.r; orb.vx = Math.abs(orb.vx); }
                        if (orb.x > stageW - orb.r) { orb.x = stageW - orb.r; orb.vx = -Math.abs(orb.vx); }
                        if (orb.y < orb.r) { orb.y = orb.r; orb.vy = Math.abs(orb.vy); }

                        if (orb.y + orb.r >= paddle.y && orb.y - orb.r <= paddle.y + paddle.h &&
                            orb.x >= paddle.x - paddle.w / 2 - 4 && orb.x <= paddle.x + paddle.w / 2 + 4 && orb.vy > 0) {
                          const offset = (orb.x - paddle.x) / (paddle.w / 2);
                          orb.vx = offset * (264 + level * 15);
                          orb.vy = -Math.min(410, Math.abs(orb.vy) * 1.02 + (keys.up ? 28 : 0));
                          pulse = 1.0;
                        }

                        let remaining = 0;
                        let scoreChanged = false;
                        for (let i = 0; i < bricks.length; i++) {
                          const b = bricks[i];
                          if (!b.alive) continue;
                          remaining++;
                          if (orb.x + orb.r > b.x && orb.x - orb.r < b.x + b.w &&
                              orb.y + orb.r > b.y && orb.y - orb.r < b.y + b.h) {
                            b.alive = false;
                            orb.vy *= -1;
                            score += 15;
                            scoreChanged = true;
                            spawnBurst(b.x + b.w / 2, b.y + b.h / 2, b.hue);
                            remaining--;
                          }
                        }
                        if (remaining === 0) {
                          level++;
                          scoreChanged = true;
                          orb = { x: paddle.x, y: Math.round(stageH * 0.54), vx: 168, vy: -(204 + level * 12), r: orb.r };
                          initBricks();
                        }

                        if (orb.y > stageH + 22) {
                          score = Math.max(0, score - 10);
                          scoreChanged = true;
                          orb = { x: stageW * 0.5, y: Math.round(stageH * 0.52), vx: (Math.random() > 0.5 ? 156 : -156), vy: -192, r: orb.r };
                        }
                        if (scoreChanged) updateHud();
                      }

                      ctx.fillStyle = '#0B101B';
                      ctx.fillRect(0, 0, stageW, stageH);

                      // Single batched background grid draw call
                      ctx.strokeStyle = 'rgba(91, 155, 255, 0.08)';
                      ctx.lineWidth = 1;
                      ctx.beginPath();
                      for (let g = 34; g < stageW; g += 34) {
                        ctx.moveTo(g, 0); ctx.lineTo(g, stageH);
                      }
                      for (let g = 38; g < stageH; g += 38) {
                        ctx.moveTo(0, g); ctx.lineTo(stageW, g);
                      }
                      ctx.stroke();

                      let lastHue = '';
                      for (let i = 0; i < bricks.length; i++) {
                        const b = bricks[i];
                        if (!b.alive) continue;
                        if (b.hue !== lastHue) { ctx.fillStyle = b.hue; lastHue = b.hue; }
                        ctx.beginPath();
                        if (ctx.roundRect) ctx.roundRect(b.x, b.y, b.w, b.h, 5);
                        else ctx.rect(b.x, b.y, b.w, b.h);
                        ctx.fill();
                      }

                      if (particles.length > 0) {
                        for (let i = particles.length - 1; i >= 0; i--) {
                          const p = particles[i];
                          p.x += p.vx * dt; p.y += p.vy * dt; p.life -= dt * 3.0;
                          if (p.life <= 0) { particles.splice(i, 1); continue; }
                          ctx.globalAlpha = p.life;
                          ctx.fillStyle = p.col;
                          ctx.beginPath(); ctx.arc(p.x, p.y, 2.5, 0, Math.PI * 2); ctx.fill();
                        }
                        ctx.globalAlpha = 1;
                      }

                      ctx.fillStyle = pulse > 0.1 ? '#DCEBFF' : '#5B9BFF';
                      ctx.beginPath();
                      if (ctx.roundRect) ctx.roundRect(paddle.x - paddle.w / 2, paddle.y, paddle.w, paddle.h, 6);
                      else ctx.rect(paddle.x - paddle.w / 2, paddle.y, paddle.w, paddle.h);
                      ctx.fill();
                      pulse *= Math.exp(-7.5 * dt);

                      // Fast two-ring glow instead of per-frame radial gradient allocation
                      ctx.fillStyle = 'rgba(91, 155, 255, 0.22)';
                      ctx.beginPath(); ctx.arc(orb.x, orb.y, orb.r * 2.5, 0, Math.PI * 2); ctx.fill();
                      ctx.fillStyle = 'rgba(147, 197, 253, 0.48)';
                      ctx.beginPath(); ctx.arc(orb.x, orb.y, orb.r * 1.45, 0, Math.PI * 2); ctx.fill();
                      ctx.fillStyle = '#FFFFFF';
                      ctx.beginPath(); ctx.arc(orb.x, orb.y, orb.r * 0.72, 0, Math.PI * 2); ctx.fill();

                      __fpsFrames++;
                      if (now - __fpsLast >= 700) {
                        const fps = Math.round((__fpsFrames * 1000) / Math.max(1, now - __fpsLast));
                        console.log('__AIO_FPS__:' + fps);
                        if (fps < 40 && dpr > 1.0) resizeStage(false, 1.0);
                        __fpsFrames = 0; __fpsLast = now;
                      }
                      requestAnimationFrame(loop);
                    }
                    requestAnimationFrame(loop);
                  </script>
                </body>
                </html>
            """.trimIndent()

            ArkCategory.VISUAL_NOVEL -> """
                <!DOCTYPE html>
                <html>
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>$safeTitle</title>
                <style>
                  * { box-sizing: border-box; }
                  body { margin: 0; background: #0E1116; color: #F1F5F9; font-family: -apple-system, sans-serif; display: flex; flex-direction: column; height: 100vh; }
                  .scene { flex: 1; background: radial-gradient(circle at 50% 42%, rgba(79,139,255,0.22), #141820 70%); display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 10px; padding: 20px; }
                  .orb { width: 88px; height: 88px; border-radius: 50%; background: radial-gradient(circle at 35% 30%, #93B8FF, #2563EB 65%, #161A22); border: 1px solid #4F8BFF; box-shadow: 0 0 32px rgba(79,139,255,0.35); display: flex; align-items: center; justify-content: center; font-size: 28px; }
                  .node-tag { font-size: 11px; letter-spacing: 1px; text-transform: uppercase; color: #93B8FF; }
                  .dialogue { background: #161A22; border-top: 1px solid #2B3445; padding: 16px; display: flex; flex-direction: column; gap: 10px; }
                  .speaker { font-weight: 700; color: #93B8FF; font-size: 13px; }
                  .text { font-size: 14px; line-height: 1.5; color: #E2E8F0; min-height: 44px; }
                  .choices { display: flex; gap: 8px; flex-wrap: wrap; }
                  button { flex: 1; min-width: 120px; background: #1C222D; border: 1px solid #4F8BFF; color: #fff; padding: 10px 12px; border-radius: 999px; font-size: 13px; font-weight: 600; cursor: pointer; }
                  button:active { background: #2563EB; }
                </style>
                $ARK_CORE_SHIM
                </head>
                <body>
                  <div class="scene">
                    <div class="orb">◈</div>
                    <div class="node-tag" id="chapterTag">CHAPTER 01 · ORBITAL RELAY</div>
                  </div>
                  <div class="dialogue">
                    <div class="speaker" id="speaker">Navigator Sol</div>
                    <div class="text" id="dialogueText">Telemetry from $safeTitle is oscillating cleanly. Which vector do we inspect first?</div>
                    <div class="choices" id="choices"></div>
                  </div>
                  <script>
                    const nodes = {
                      start: {
                        tag: 'CHAPTER 01 · ORBITAL RELAY',
                        speaker: 'Navigator Sol',
                        text: 'Telemetry from $safeTitle is oscillating cleanly. Which vector do we inspect first?',
                        options: [
                          { label: 'Scan Cobalt Core', next: 'core' },
                          { label: 'Open Relay Logs', next: 'logs' }
                        ]
                      },
                      core: {
                        tag: 'CHAPTER 02 · HARMONIC CORE',
                        speaker: 'Core Resonance',
                        text: 'Phase symmetry holds within 0.02%. You stabilize the manifold before drift begins.',
                        options: [{ label: 'Restart Story', next: 'start' }]
                      },
                      logs: {
                        tag: 'CHAPTER 02 · ARCHIVE SIGNAL',
                        speaker: 'Navigator Sol',
                        text: 'An unindexed deep-space beacon pings back from sector 9. Coordinates locked.',
                        options: [
                          { label: 'Tune Beacon', next: 'core' },
                          { label: 'Reset Scene', next: 'start' }
                        ]
                      }
                    };
                    function render(key) {
                      const n = nodes[key];
                      document.getElementById('chapterTag').innerText = n.tag;
                      document.getElementById('speaker').innerText = n.speaker;
                      document.getElementById('dialogueText').innerText = n.text;
                      const c = document.getElementById('choices');
                      c.innerHTML = '';
                      n.options.forEach(opt => {
                        const btn = document.createElement('button');
                        btn.innerText = opt.label;
                        btn.onclick = () => render(opt.next);
                        c.appendChild(btn);
                      });
                    }
                    render('start');
                  </script>
                </body>
                </html>
            """.trimIndent()

            ArkCategory.MINI_APP -> """
                <!DOCTYPE html>
                <html>
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>$safeTitle</title>
                <style>
                  * { box-sizing: border-box; }
                  body { margin: 0; background: #0E1116; color: #F1F5F9; font-family: -apple-system, sans-serif; display: flex; flex-direction: column; align-items: center; justify-content: center; height: 100vh; padding: 18px; }
                  .card { width: 100%; max-width: 340px; background: #161A22; border: 1px solid #2B3445; border-radius: 20px; padding: 20px; display: flex; flex-direction: column; gap: 16px; align-items: center; }
                  .label { font-size: 12px; color: #94A3B8; text-transform: uppercase; letter-spacing: 0.8px; }
                  .clock { font-size: 46px; font-weight: 700; font-variant-numeric: tabular-nums; color: #93B8FF; }
                  .row { display: flex; gap: 10px; width: 100%; }
                  button { flex: 1; padding: 12px; border-radius: 999px; border: 1px solid #2B3445; background: #1C222D; color: #fff; font-weight: 600; cursor: pointer; }
                  button.primary { background: #2563EB; border-color: #4F8BFF; }
                </style>
                $ARK_CORE_SHIM
                </head>
                <body>
                  <div class="card">
                    <div class="label">$safeTitle</div>
                    <div class="clock" id="clock">25:00</div>
                    <div class="row">
                      <button class="primary" id="toggleBtn" onclick="toggle()">Start</button>
                      <button onclick="resetTimer()">Reset</button>
                    </div>
                  </div>
                  <script>
                    let remaining = 25 * 60;
                    let running = false;
                    let timer = null;
                    function paint() {
                      const m = String(Math.floor(remaining / 60)).padStart(2, '0');
                      const s = String(remaining % 60).padStart(2, '0');
                      document.getElementById('clock').innerText = m + ':' + s;
                    }
                    function toggle() {
                      running = !running;
                      document.getElementById('toggleBtn').innerText = running ? 'Pause' : 'Resume';
                      if (running && !timer) {
                        timer = setInterval(() => {
                          if (running && remaining > 0) { remaining--; paint(); }
                        }, 1000);
                      }
                    }
                    function resetTimer() {
                      running = false;
                      remaining = 25 * 60;
                      document.getElementById('toggleBtn').innerText = 'Start';
                      paint();
                    }
                  </script>
                </body>
                </html>
            """.trimIndent()

            else -> """
                <!DOCTYPE html>
                <html>
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>$safeTitle</title>
                <style>
                  body { margin: 0; background: #0E1116; color: #F1F5F9; font-family: -apple-system, sans-serif; display: flex; flex-direction: column; align-items: center; justify-content: center; height: 100vh; }
                  canvas { background: #141820; border: 1px solid #2B3445; border-radius: 16px; max-width: 92vw; }
                  .title { margin-bottom: 10px; font-size: 13px; font-weight: 600; color: #93B8FF; letter-spacing: 0.6px; }
                </style>
                $ARK_CORE_SHIM
                </head>
                <body>
                  <div class="title">$safeTitle</div>
                  <canvas id="mathCanvas" width="320" height="320"></canvas>
                  <script>
                    const canvas = document.getElementById('mathCanvas');
                    const ctx = canvas.getContext('2d');
                    let angle = 0;
                    function draw() {
                      ctx.fillStyle = 'rgba(20, 24, 32, 0.22)';
                      ctx.fillRect(0, 0, canvas.width, canvas.height);
                      ctx.save();
                      ctx.translate(canvas.width / 2, canvas.height / 2);
                      ctx.strokeStyle = '#4F8BFF';
                      ctx.lineWidth = 2.0;
                      ctx.beginPath();
                      for (let i = 0; i <= 240; i++) {
                        let a = i * 0.08 + angle;
                        let r = 104 * Math.cos(4 * a) * Math.sin(angle * 0.4 + 1.0);
                        let x = r * Math.cos(a);
                        let y = r * Math.sin(a);
                        if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
                      }
                      ctx.stroke();
                      ctx.strokeStyle = '#93B8FF';
                      ctx.lineWidth = 1.0;
                      ctx.beginPath();
                      ctx.arc(0, 0, 118, 0, Math.PI * 2);
                      ctx.stroke();
                      ctx.restore();
                      angle += 0.018;
                      requestAnimationFrame(draw);
                    }
                    draw();
                  </script>
                </body>
                </html>
            """.trimIndent()
        }

        return ArkProject(
            title = safeTitle,
            description = "${category.label} · AIO Create",
            category = category,
            htmlContent = html
        )
    }
}
