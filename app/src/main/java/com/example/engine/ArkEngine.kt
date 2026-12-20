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
        <script data-aio-runtime="core">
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
            var msg = (e && e.message) ? String(e.message) : 'Script error';
            if (msg.indexOf('ResizeObserver loop') >= 0) return;
            console.error('[AIO Runtime] ' + msg + ' (L' + (e.lineno || 0) + ')');
          });
          window.addEventListener('unhandledrejection', function(e) {
            var reason = e.reason ? (e.reason.message || String(e.reason)) : 'Promise rejected';
            if (String(reason).indexOf('ResizeObserver loop') >= 0) return;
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
              // 3. Protect top HUD elements (fixed, absolute, or flush static) from colliding with status bar / cutout
              var safeTopPx = 0;
              try {
                safeTopPx = Number((window.__AIO_VIEWPORT__ && window.__AIO_VIEWPORT__.safeTop) || 0) || 0;
                if (safeTopPx <= 0) {
                  var cssTop = window.getComputedStyle(document.documentElement).getPropertyValue('--aio-safe-top');
                  safeTopPx = parseFloat(cssTop) || 0;
                }
              } catch (_) {}
              var effectiveSafeTop = safeTopPx >= 12 ? safeTopPx : 0;
              var huds = document.body.querySelectorAll('div, header, span, p');
              var hLimit = Math.min(huds.length, 160);
              for (var hi = 0; hi < hLimit; hi++) {
                var hel = huds[hi];
                if (!hel || hel.tagName === 'CANVAS') continue;
                var hcs = window.getComputedStyle(hel);
                if (hcs.display === 'none') continue;
                var hr = hel.getBoundingClientRect();
                if ((hcs.position === 'fixed' || hcs.position === 'absolute') && effectiveSafeTop >= 12) {
                  if (hr.height > 4 && hr.height < 96 && hr.top >= -4 && hr.top < effectiveSafeTop + 4 && !(hr.width > vw * 0.92 && hr.height > vh * 0.45)) {
                    var shift = Math.round(effectiveSafeTop + 8);
                    hel.style.top = shift + 'px';
                  }
                } else if (effectiveSafeTop >= 12 && hr.height > 4 && hr.height < 52 && hr.width < vw * 0.85 && hr.top >= -2 && hr.top < effectiveSafeTop && (hel.innerText || '').trim().length > 0 && (hel.innerText || '').trim().length < 64) {
                  hel.style.paddingTop = Math.round(effectiveSafeTop + 6) + 'px';
                }
              }

              // 4. Adapt desktop-only "Press any key to start" prompts cleanly for touchscreens (DOM + Canvas)
              try {
                if (!window.__aioFillTextPatched && typeof CanvasRenderingContext2D !== 'undefined') {
                  window.__aioFillTextPatched = true;
                  var origFillText = CanvasRenderingContext2D.prototype.fillText;
                  CanvasRenderingContext2D.prototype.fillText = function(text, x, y, maxWidth) {
                    var s = typeof text === 'string'
                      ? text.replace(/press\s+(?:any\s+)?key\s+to\s+(start|begin|play|continue)/ig, 'Tap anywhere to $1')
                      : text;
                    return maxWidth !== undefined
                      ? origFillText.call(this, s, x, y, maxWidth)
                      : origFillText.call(this, s, x, y);
                  };
                }
              } catch (_) {}
              var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null, false);
              var tn;
              var foundKeyPrompt = false;
              var promptContainers = [];
              while ((tn = walker.nextNode())) {
                var val = tn.nodeValue || '';
                if (/press\s+(?:any\s+)?key\s+to\s+(?:start|begin|play|continue)/i.test(val)) {
                  tn.nodeValue = val.replace(/press\s+(?:any\s+)?key\s+to\s+(start|begin|play|continue)/ig, 'Tap anywhere to $1');
                  foundKeyPrompt = true;
                  if (tn.parentElement) promptContainers.push(tn.parentElement);
                } else if (/tap\s+anywhere\s+to\s+(?:start|begin|play|continue)/i.test(val)) {
                  if (tn.parentElement) promptContainers.push(tn.parentElement);
                }
              }
              // Keep touch prompt from obscuring primary menu buttons (e.g. Continue / Play)
              if (promptContainers.length > 0) {
                var menuBtns = document.body.querySelectorAll('button, [role="button"]');
                for (var pi = 0; pi < promptContainers.length; pi++) {
                  var pEl = promptContainers[pi];
                  if (pEl.tagName === 'BUTTON') continue;
                  var prPrompt = pEl.getBoundingClientRect();
                  for (var mbi = 0; mbi < menuBtns.length; mbi++) {
                    var br = menuBtns[mbi].getBoundingClientRect();
                    if (br.width > 16 && br.height > 16 &&
                        prPrompt.left < br.right && prPrompt.right > br.left &&
                        prPrompt.top < br.bottom && prPrompt.bottom > br.top) {
                      pEl.style.display = 'none';
                      break;
                    }
                  }
                }
              }
              if (foundKeyPrompt && !window.__aioTouchStartWired) {
                window.__aioTouchStartWired = true;
                var fireTouchStart = function() {
                  window.__aioDispatchKey('keydown', ' ', 'Space', 32);
                  window.__aioDispatchKey('keydown', 'Enter', 'Enter', 13);
                  window.__aioDispatchKey('keyup', ' ', 'Space', 32);
                  var btn = document.querySelector('[data-aio-start], #startBtn, .start-btn');
                  if (btn && typeof btn.click === 'function') btn.click();
                };
                window.addEventListener('pointerdown', fireTouchStart, { once: true, passive: true });
              }
            } catch (_) {
            } finally {
              healingLayout = false;
            }
          }
          window.addEventListener('webglcontextlost', function(e) {
            try { if (e && typeof e.preventDefault === 'function') e.preventDefault(); } catch (_) {}
          }, true);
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
              var roRaf = 0;
              var ro = new ResizeObserver(function() {
                if (roRaf) return;
                roRaf = requestAnimationFrame(function() {
                  roRaf = 0;
                  notifyViewportIfChanged();
                });
              });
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
            setTimeout(healLayout, 950);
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
          input, textarea, select, [contenteditable] {
            -webkit-user-select: text !important;
            user-select: text !important;
            touch-action: manipulation !important;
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
        val cleanedInput = CreationLibraryHelper.sanitizeCreationPayload(rawCode)
        val directAio = AioFormat.isAioSource(cleanedInput)
        val envelope = if (!directAio) AioCreationCatalog.parseEnvelope(cleanedInput) else null
        val unwrappedCode = CreationLibraryHelper.sanitizeCreationPayload(envelope?.code ?: cleanedInput)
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
            trimmedCode.isBlank() -> buildHonestEmptyShell(cleanTitle)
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
            trimmedCode.isBlank() -> "The generated creation block was empty. Output the complete, runnable HTML/CSS/JS implementation for \"$cleanTitle\" from scratch with zero placeholders."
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
        val trimmed = CreationLibraryHelper.sanitizeCreationPayload(rawHtml)
        if (trimmed.isBlank()) return ""
        val unwrapped = CreationLibraryHelper.sanitizeCreationPayload(AioCreationCatalog.parseEnvelope(trimmed)?.code ?: trimmed)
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

    private const val THREE_IMPORT_MAP = """
        <script type="importmap" data-aio-runtime="three-importmap">
        {
          "imports": {
            "three": "https://aio.ark.local/vendor/three/three.module.min.js",
            "three/": "https://aio.ark.local/vendor/three/",
            "three/addons/": "https://aio.ark.local/vendor/three/jsm/",
            "three/examples/jsm/": "https://aio.ark.local/vendor/three/jsm/"
          }
        }
        </script>
    """

    private val SCRIPT_OPEN_BODY = Regex("""<script\b([^>]*)>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
    private val ESM_SYNTAX = Regex("""(?:^|[\n;])\s*(?:import\s*(?:[*{\w$]|["'])|export\s+(?:default|const|let|var|function|class|async|\{))""")
    private val BARE_THREE_MAIN = Regex("""(\bfrom\s*|import\s*\(\s*|import\s+)(['"])three\2""")
    private val BARE_THREE_ADDONS = Regex("""(\bfrom\s*|import\s*\(\s*|import\s+)(['"])three/(?:addons|examples/jsm)/([^'"]+)\2""")
    private val INLINE_TS_HINT = Regex("""\b(?:interface|enum)\s+[A-Za-z_$]|:\s*THREE\.[A-Za-z0-9_$]+|\bas\s+THREE\.[A-Za-z0-9_$]+|\b(?:private|public|protected|readonly)\s+[A-Za-z_$]""")

    private val THREE_CDN_MAIN_REGEX = Regex(
        """https?://(?:unpkg\.com|cdn\.jsdelivr\.net/npm|esm\.sh|cdnjs\.cloudflare\.com/ajax/libs)/three(?:@[^/'"\s]+)?/(?:build/)?three\.(?:module\.)?(?:min\.)?js(?:\?[^'"\s]*)?"""
    )
    private val THREE_CDN_ADDONS_REGEX = Regex(
        """https?://(?:unpkg\.com|cdn\.jsdelivr\.net/npm|esm\.sh)/three(?:@[^/'"\s]+)?/(?:examples/jsm|jsm)/([^'"\s?]+)(?:\?[^'"\s]*)?"""
    )
    private val THREE_CDN_ROOT_REGEX = Regex(
        """https?://(?:unpkg\.com|cdn\.jsdelivr\.net/npm|esm\.sh)/three(?:@[^/'"\s]+)?/?(?=["'])"""
    )

    /**
     * Promotes inline classic <script> tags containing ES module `import`/`export` syntax to `<script type="module">`,
     * strips accidental TypeScript residue, rewrites bare `three` module specifiers and CDN Three.js URLs
     * to local offline bundled HTTPS URLs, and injects or repairs the `three` + `three/addons/` importmap before the first script.
     */
    fun normalizeScriptsAndImports(html: String): String {
        val preRewritten = html
            .replace(THREE_CDN_MAIN_REGEX, "https://aio.ark.local/vendor/three/three.module.min.js")
            .replace(THREE_CDN_ADDONS_REGEX, "https://aio.ark.local/vendor/three/jsm/$1")
            .replace(THREE_CDN_ROOT_REGEX, "https://aio.ark.local/vendor/three/three.module.min.js")

        val hadThreeOrModule = preRewritten.contains("from 'three", ignoreCase = true) ||
            preRewritten.contains("from \"three", ignoreCase = true) ||
            preRewritten.contains("from'three", ignoreCase = true) ||
            preRewritten.contains("from\"three", ignoreCase = true) ||
            preRewritten.contains("import('three", ignoreCase = true) ||
            preRewritten.contains("import(\"three", ignoreCase = true) ||
            preRewritten.contains("type=\"module\"", ignoreCase = true) ||
            preRewritten.contains("type='module'", ignoreCase = true)

        val normalizedScripts = SCRIPT_OPEN_BODY.replace(preRewritten) { match ->
            val attrs = match.groupValues[1]
            var body = match.groupValues[2]
            val hasSrc = Regex("""\bsrc\s*=""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            val isImportMap = Regex("""\btype\s*=\s*["']importmap["']""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            val isJsonType = Regex("""\btype\s*=\s*["']application/(?:ld\+)?json["']""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            if (isImportMap) {
                // Ensure any existing importmap containing three maps to local bundled assets
                if (body.contains("\"three", ignoreCase = true) && !body.contains("https://aio.ark.local/vendor/three/")) {
                    return@replace THREE_IMPORT_MAP.trimIndent()
                }
                return@replace match.value
            }
            if (hasSrc || isJsonType) {
                return@replace match.value
            }

            if (INLINE_TS_HINT.containsMatchIn(body) || ArkAuditEngine.looksLikeTypeScriptOrSdk(body)) {
                body = ArkAuditEngine.transpileTypeScriptToJs(body, preserveModuleBindings = true)
            }

            val hasEsm = ESM_SYNTAX.containsMatchIn(body)
            val isModuleAttr = Regex("""\btype\s*=\s*["']module["']""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            if (hasEsm || isModuleAttr || body.contains("from 'three") || body.contains("from \"three")) {
                body = BARE_THREE_ADDONS.replace(body) { m ->
                    val prefix = m.groupValues[1]
                    val quote = m.groupValues[2]
                    val subpath = m.groupValues[3].removePrefix("/")
                    "${prefix}${quote}https://aio.ark.local/vendor/three/jsm/$subpath${quote}"
                }
                body = BARE_THREE_MAIN.replace(body) { m ->
                    val prefix = m.groupValues[1]
                    val quote = m.groupValues[2]
                    "${prefix}${quote}https://aio.ark.local/vendor/three/three.module.min.js${quote}"
                }
            }

            val hasType = Regex("""\btype\s*=""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            val isClassicType = Regex("""\btype\s*=\s*["']text/javascript["']""", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            if ((!hasType || isClassicType) && (hasEsm || body.contains("https://aio.ark.local/vendor/three/"))) {
                val cleanedAttrs = attrs.replace(Regex("""\btype\s*=\s*["']text/javascript["']""", RegexOption.IGNORE_CASE), "").trim()
                val attrSuffix = if (cleanedAttrs.isNotEmpty()) " $cleanedAttrs" else ""
                "<script type=\"module\"$attrSuffix>$body</script>"
            } else {
                "<script$attrs>$body</script>"
            }
        }

        val needsImportMap = (hadThreeOrModule ||
            normalizedScripts.contains("https://aio.ark.local/vendor/three/", ignoreCase = true) ||
            normalizedScripts.contains("type=\"module\"", ignoreCase = true) ||
            normalizedScripts.contains("type='module'", ignoreCase = true)) &&
            !normalizedScripts.contains("type=\"importmap\"", ignoreCase = true) &&
            !normalizedScripts.contains("type='importmap'", ignoreCase = true)

        if (!needsImportMap) return normalizedScripts

        val firstScriptIdx = normalizedScripts.indexOf("<script", ignoreCase = true)
        return if (firstScriptIdx >= 0) {
            normalizedScripts.substring(0, firstScriptIdx) + THREE_IMPORT_MAP.trimIndent() + "\n" + normalizedScripts.substring(firstScriptIdx)
        } else {
            val headClose = normalizedScripts.indexOf("</head>", ignoreCase = true)
            if (headClose >= 0) {
                normalizedScripts.substring(0, headClose) + "\n" + THREE_IMPORT_MAP.trimIndent() + "\n" + normalizedScripts.substring(headClose)
            } else {
                THREE_IMPORT_MAP.trimIndent() + "\n" + normalizedScripts
            }
        }
    }

    private fun ensureRuntimeInstrumented(fullHtml: String, category: ArkCategory): String {
        val normalized = normalizeScriptsAndImports(fullHtml)
        if (normalized.contains("__aioDispatchKey")) return ArkProjectBundler.injectSafeAreaCssIfMissing(normalized)
        val layoutMeta = if (shouldLockTouchScroll(normalized, category)) {
            ARK_TOUCH_RESET_STYLE
        } else {
            ARK_RESPONSIVE_BASE_STYLE
        }
        val viewportMeta = if (!normalized.contains("name=\"viewport\"", ignoreCase = true) &&
            !normalized.contains("name='viewport'", ignoreCase = true)
        ) {
            """<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover">"""
        } else ""
        val shim = runtimeShimFor(normalized)
        val injection = "$viewportMeta\n$layoutMeta\n$shim"
        val headOpenIdx = normalized.indexOf("<head>", ignoreCase = true)
        val headCloseIdx = normalized.indexOf("</head>", ignoreCase = true)
        val withShim = when {
            headOpenIdx >= 0 && (headCloseIdx < 0 || !normalized.contains("type=\"importmap\"", ignoreCase = true)) -> {
                if (headCloseIdx >= 0) {
                    normalized.substring(0, headCloseIdx) + "\n$injection\n" + normalized.substring(headCloseIdx)
                } else {
                    "$injection\n$normalized"
                }
            }
            headOpenIdx >= 0 -> {
                // Keep importmap intact before any module scripts, insert shim right after <head>
                val insertPos = headOpenIdx + "<head>".length
                normalized.substring(0, insertPos) + "\n$injection\n" + normalized.substring(insertPos)
            }
            else -> {
                val bodyOpenIdx = normalized.indexOf("<body", ignoreCase = true)
                if (bodyOpenIdx >= 0) {
                    normalized.substring(0, bodyOpenIdx) + "\n<head>$injection</head>\n" + normalized.substring(bodyOpenIdx)
                } else {
                    "$injection\n$normalized"
                }
            }
        }
        return ArkProjectBundler.injectSafeAreaCssIfMissing(normalizeScriptsAndImports(withShim))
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
        val isEsmJs = isPureJs && ESM_SYNTAX.containsMatchIn(snippet)
        val bodyPayload = if (isPureJs) {
            val openScript = if (isEsmJs) "<script type=\"module\">" else "<script>"
            """
            <canvas id="gameCanvas" width="360" height="400"></canvas>
            $openScript
              window.canvas = document.getElementById('gameCanvas');
              window.ctx = window.canvas.getContext('2d');
              $snippet
            </script>
            """.trimIndent()
        } else {
            snippet
        }
        val shim = runtimeShimFor(snippet, forceLegacySdk = forceLegacySdk)
        val rawDoc = """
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
              input, textarea, select, [contenteditable] {
                -webkit-user-select: text !important;
                user-select: text !important;
                touch-action: manipulation !important;
              }
            </style>
            $shim
            </head>
            <body data-aio-runtime="shell">
            <!-- aio-user-start -->
            $bodyPayload
            <!-- aio-user-end -->
            </body>
            </html>
        """.trimIndent()
        return normalizeScriptsAndImports(rawDoc)
    }

    /**
     * Translates a runtime line number reported by WebView ConsoleMessage or window.onerror back to the
     * exact 1-based line number in the original user source code before runtime instrumentation.
     */
    fun mapRuntimeLineToUserLine(
        rawHtml: String,
        runtimeHtml: String,
        runtimeLine: Int
    ): Int {
        if (rawHtml.isBlank() || runtimeLine <= 0) return maxOf(1, runtimeLine)
        val rLines = runtimeHtml.lines()
        val uLines = rawHtml.lines()
        if (rLines.isEmpty() || uLines.isEmpty()) return runtimeLine.coerceIn(1, maxOf(1, uLines.size))

        // Case 1: Wrapped in shell with markers
        val userStartIdx = rLines.indexOfFirst { it.contains("<!-- aio-user-start -->") }
        val userEndIdx = rLines.indexOfFirst { it.contains("<!-- aio-user-end -->") }
        if (userStartIdx >= 0 && userEndIdx > userStartIdx) {
            val userStartLine = userStartIdx + 2 // 1-based line right after the marker
            val userEndLine = userEndIdx // 1-based line of the end marker
            return if (runtimeLine in userStartLine until userEndLine) {
                (runtimeLine - userStartLine + 1).coerceIn(1, uLines.size)
            } else if (runtimeLine < userStartLine) {
                1
            } else {
                uLines.size
            }
        }

        // Case 2: Full HTML document with injected runtime shims
        val isInjected = BooleanArray(rLines.size)
        var insideInjected = false
        for (i in rLines.indices) {
            val line = rLines[i]
            if (line.contains("data-aio-runtime=\"") || line.contains("data-aio-runtime='")) {
                insideInjected = true
            }
            if (insideInjected) {
                isInjected[i] = true
                if (line.contains("</script>") || line.contains("</style>")) {
                    insideInjected = false
                }
            }
        }

        val clampedRuntime = runtimeLine.coerceIn(1, rLines.size)
        var nonInjectedCount = 0
        for (i in 0 until clampedRuntime) {
            if (!isInjected[i]) nonInjectedCount++
        }
        val candidate = nonInjectedCount.coerceIn(1, uLines.size)

        // Match refinement: look for identical line text in a narrow radius
        val runtimeText = rLines[clampedRuntime - 1].trim()
        if (runtimeText.length >= 4) {
            val center = candidate - 1
            val radius = 4
            val start = (center - radius).coerceAtLeast(0)
            val end = (center + radius).coerceAtMost(uLines.lastIndex)
            for (j in start..end) {
                if (uLines[j].trim() == runtimeText) {
                    return j + 1
                }
            }
        }
        return candidate
    }

    private fun buildHonestEmptyShell(title: String): String {
        val safeTitle = title
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover" />
              <title>$safeTitle</title>
              <style>
                html, body { margin: 0; width: 100%; height: 100%; background: #0a0d14; color: #e2e8f0; font-family: system-ui, sans-serif; display: grid; place-items: center; padding: 24px; box-sizing: border-box; text-align: center; }
                .msg { max-width: 320px; opacity: 0.82; line-height: 1.5; font-size: 14px; }
              </style>
            </head>
            <body>
              <div class="msg"><strong>$safeTitle</strong><br />No runnable code was generated yet. Retry or refine your prompt to build this project.</div>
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
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover">
                <title>$safeTitle</title>
                <style>
                  :root {
                    --bg: #070B14;
                    --panel: rgba(14, 21, 37, 0.88);
                    --line: rgba(148, 163, 184, 0.22);
                    --ink: #F1F5F9;
                    --muted: #94A3B8;
                    --accent: #38BDF8;
                    --accent2: #F59E0B;
                  }
                  * { box-sizing: border-box; touch-action: none; -webkit-user-select: none; user-select: none; }
                  html, body {
                    margin: 0;
                    padding: 0;
                    width: 100%;
                    height: 100%;
                    height: 100vh;
                    background: var(--bg);
                    color: var(--ink);
                    font-family: 'Space Grotesk', system-ui, sans-serif;
                    overflow: hidden;
                  }
                  .hud-bar {
                    position: fixed;
                    top: calc(10px + env(safe-area-inset-top, 0px));
                    left: 14px;
                    right: 14px;
                    z-index: 4;
                    display: flex;
                    justify-content: space-between;
                    align-items: center;
                    gap: 8px;
                    pointer-events: none;
                  }
                  .hud-stats {
                    display: flex;
                    gap: 14px;
                    padding: 8px 14px;
                    border-radius: 14px;
                    background: var(--panel);
                    border: 1px solid var(--line);
                    font-size: 12px;
                    font-weight: 700;
                    letter-spacing: 0.6px;
                    color: #BAE6FD;
                    pointer-events: auto;
                  }
                  .hud-actions {
                    display: flex;
                    gap: 8px;
                    pointer-events: auto;
                  }
                  .icon-btn {
                    min-width: 44px;
                    min-height: 44px;
                    border-radius: 12px;
                    border: 1px solid var(--line);
                    background: var(--panel);
                    color: var(--ink);
                    display: inline-flex;
                    align-items: center;
                    justify-content: center;
                    cursor: pointer;
                    transition: transform .15s, border-color .2s;
                  }
                  .icon-btn:active { transform: scale(0.92); border-color: var(--accent); }
                  canvas {
                    background: radial-gradient(circle at 50% 24%, #14223D, #070B14 78%);
                    display: block;
                    width: 100%;
                    height: 100%;
                    height: 100vh;
                  }
                  .overlay {
                    position: fixed;
                    inset: 0;
                    z-index: 6;
                    display: flex;
                    align-items: center;
                    justify-content: center;
                    padding: 24px;
                    background: rgba(5, 8, 15, 0.72);
                    backdrop-filter: blur(8px);
                    transition: opacity .24s ease;
                  }
                  .overlay.hidden { opacity: 0; pointer-events: none; }
                  .sheet {
                    width: 100%;
                    max-width: 340px;
                    background: linear-gradient(160deg, rgba(19, 28, 49, 0.96), rgba(9, 14, 26, 0.96));
                    border: 1px solid rgba(56, 189, 248, 0.34);
                    border-radius: 22px;
                    padding: 24px 20px;
                    display: flex;
                    flex-direction: column;
                    gap: 14px;
                    text-align: center;
                    box-shadow: 0 24px 50px rgba(0,0,0,0.6);
                  }
                  .sheet h1, .sheet h2 { margin: 0; font-size: 24px; letter-spacing: -0.02em; }
                  .sheet p { margin: 0; color: var(--muted); font-size: 13.5px; line-height: 1.45; }
                  .primary-btn {
                    min-height: 46px;
                    border-radius: 14px;
                    border: 1px solid rgba(255,255,255,0.18);
                    background: linear-gradient(135deg, var(--accent), #2563EB);
                    color: #031122;
                    font-weight: 700;
                    font-size: 14px;
                    display: inline-flex;
                    align-items: center;
                    justify-content: center;
                    gap: 8px;
                    cursor: pointer;
                    transition: transform .15s;
                  }
                  .primary-btn:active { transform: scale(0.96); }
                  .hint {
                    position: fixed;
                    bottom: calc(10px + env(safe-area-inset-bottom, 0px));
                    left: 0;
                    right: 0;
                    z-index: 2;
                    font-size: 11px;
                    color: rgba(148, 163, 184, 0.74);
                    text-align: center;
                    pointer-events: none;
                  }
                </style>
                $ARK_CORE_SHIM
                </head>
                <body>
                  <div class="hud-bar">
                    <div class="hud-stats">
                      <span id="scoreLbl">SHARDS 0</span>
                      <span id="bestLbl">PEAK 0</span>
                      <span id="levelLbl">SECTOR 1</span>
                    </div>
                    <div class="hud-actions">
                      <button class="icon-btn" id="muteBtn" aria-label="Toggle audio" title="Toggle audio">
                        <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5"/><path d="M15.54 8.46a5 5 0 0 1 0 7.07"/></svg>
                      </button>
                      <button class="icon-btn" id="pauseBtn" aria-label="Pause arena" title="Pause">
                        <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="6" y="4" width="4" height="16" rx="1"/><rect x="14" y="4" width="4" height="16" rx="1"/></svg>
                      </button>
                    </div>
                  </div>
                  <div class="overlay" id="titleOverlay">
                    <div class="sheet">
                      <h1>$safeTitle</h1>
                      <p>Deflect solar pulse projectiles into prismatic crystal arrays before thermal drift settles.</p>
                      <button class="primary-btn" id="startBtn" data-aio-start="1" aria-label="Launch arena">
                        <svg width="16" height="16" viewBox="0 0 24 24" fill="currentColor"><polygon points="6 4 20 12 6 20 6 4"/></svg>
                        <span>Enter Arena</span>
                      </button>
                    </div>
                  </div>
                  <div class="overlay hidden" id="pauseOverlay">
                    <div class="sheet">
                      <h2>Paused</h2>
                      <p>Hold position or reset this sector.</p>
                      <button class="primary-btn" id="resumeBtn" aria-label="Resume play">Resume</button>
                      <button class="icon-btn" id="resetBtn" style="width:100%" aria-label="Restart sector">Restart Sector</button>
                    </div>
                  </div>
                  <canvas id="gameCanvas" width="360" height="640"></canvas>
                  <div class="hint" id="hintLbl">Drag deflector or use arrows · Tap Space to surge</div>
                  <script>
                    const canvas = document.getElementById('gameCanvas');
                    const ctx = canvas.getContext('2d', { alpha: false });
                    const scoreEl = document.getElementById('scoreLbl');
                    const bestEl = document.getElementById('bestLbl');
                    const levelEl = document.getElementById('levelLbl');
                    const titleOverlay = document.getElementById('titleOverlay');
                    const pauseOverlay = document.getElementById('pauseOverlay');
                    const startBtn = document.getElementById('startBtn');
                    const pauseBtn = document.getElementById('pauseBtn');
                    const resumeBtn = document.getElementById('resumeBtn');
                    const resetBtn = document.getElementById('resetBtn');
                    const muteBtn = document.getElementById('muteBtn');
                    let lastScoreTxt = '', lastBestTxt = '', lastLevelTxt = '';
                    let stageW = 360, stageH = 640;
                    let dpr = Math.min(window.devicePixelRatio || 1, 1.5);
                    let score = 0, best = 0, level = 1, shake = 0, muted = false;
                    try { best = Number(localStorage.getItem('aio_ark_best_score') || '0') || 0; } catch (_) {}
                    let gameState = 'title';
                    let keys = { left: false, right: false, up: false };
                    let paddle = { x: 180, y: 520, w: 86, h: 12, speed: 420 };
                    let orb = { x: 180, y: 320, vx: 186, vy: -222, r: 9 };
                    let bricks = [], particles = [], pulse = 0;

                    function playTone(freq, dur) {
                      if (muted) return;
                      try {
                        if (window.aio && window.aio.sfx) { window.aio.sfx(freq, dur); return; }
                        const AC = window.AudioContext || window.webkitAudioContext;
                        if (!AC) return;
                        window.__ac = window.__ac || new AC();
                        const osc = window.__ac.createOscillator();
                        const gain = window.__ac.createGain();
                        osc.frequency.value = freq;
                        gain.gain.setValueAtTime(0.06, window.__ac.currentTime);
                        gain.gain.exponentialRampToValueAtTime(0.001, window.__ac.currentTime + dur);
                        osc.connect(gain); gain.connect(window.__ac.destination);
                        osc.start(); osc.stop(window.__ac.currentTime + dur);
                      } catch (_) {}
                    }

                    function setState(next) {
                      gameState = next;
                      titleOverlay.classList.toggle('hidden', next !== 'title');
                      pauseOverlay.classList.toggle('hidden', next !== 'paused');
                      updateHud();
                    }
                    startBtn.addEventListener('click', () => { setState('playing'); playTone(520, 0.08); });
                    pauseBtn.addEventListener('click', () => setState(gameState === 'paused' ? 'playing' : 'paused'));
                    resumeBtn.addEventListener('click', () => setState('playing'));
                    resetBtn.addEventListener('click', () => { score = 0; level = 1; initBricks(); resizeStage(true); setState('playing'); });
                    muteBtn.addEventListener('click', () => { muted = !muted; muteBtn.style.opacity = muted ? '0.45' : '1'; });

                    function layoutBricks(preserveAlive) {
                      const prev = preserveAlive ? bricks.map((b) => b.alive) : [];
                      bricks = [];
                      const cols = Math.max(5, Math.min(9, Math.floor(stageW / 58)));
                      const rows = 3 + Math.min(3, level - 1);
                      const gap = Math.max(5, Math.round(stageW * 0.016));
                      const padX = Math.max(12, Math.round(stageW * 0.04));
                      const bw = (stageW - padX * 2 - gap * (cols - 1)) / cols;
                      const bh = Math.max(13, Math.min(22, Math.round(stageH * 0.028)));
                      const startY = Math.max(66, Math.round(stageH * 0.13));
                      let idx = 0;
                      for (let r = 0; r < rows; r++) {
                        for (let c = 0; c < cols; c++) {
                          bricks.push({
                            x: padX + c * (bw + gap),
                            y: startY + r * (bh + gap),
                            w: bw,
                            h: bh,
                            alive: preserveAlive && idx < prev.length ? prev[idx] : true,
                            hue: r === 0 ? '#F59E0B' : (r === 1 ? '#38BDF8' : '#818CF8')
                          });
                          idx++;
                        }
                      }
                    }

                    function measureViewport() {
                      const rect = canvas.getBoundingClientRect ? canvas.getBoundingClientRect() : { width: 0, height: 0 };
                      const rawW = window.innerWidth || rect.width || (document.documentElement ? document.documentElement.clientWidth : 0) || 0;
                      const rawH = window.innerHeight || rect.height || (document.documentElement ? document.documentElement.clientHeight : 0) || 0;
                      return { w: Math.max(240, Math.round(rawW || 360)), h: Math.max(240, Math.round(rawH || 640)) };
                    }

                    function resizeStage(isInitial, forceDpr) {
                      const dim = measureViewport();
                      const w = dim.w, h = dim.h;
                      const nextDpr = forceDpr || Math.min(window.devicePixelRatio || 1, 1.5);
                      if (!isInitial && w === stageW && h === stageH && nextDpr === dpr) return;
                      const rx = stageW > 0 ? paddle.x / stageW : 0.5;
                      stageW = w; stageH = h; dpr = nextDpr;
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
                      if (isInitial) { orb.x = w * 0.5; orb.y = Math.round(h * 0.54); }
                      layoutBricks(!isInitial && bricks.length > 0);
                    }

                    function initBricks() { layoutBricks(false); }
                    resizeStage(true);
                    window.addEventListener('resize', () => resizeStage(false));

                    function spawnBurst(x, y, col) {
                      for (let i = 0; i < 10; i++) {
                        if (particles.length >= 72) particles.shift();
                        const a = (Math.PI * 2 * i) / 10;
                        particles.push({ x, y, vx: Math.cos(a) * 155, vy: Math.sin(a) * 155, life: 1.0, col });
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
                      if (e.key === ' ') {
                        if (gameState === 'title') setState('playing');
                        else { orb.vy = Math.sign(orb.vy || -1) * Math.min(430, Math.abs(orb.vy) * 1.08); pulse = 1.0; }
                      }
                      if (e.key === 'Enter' || e.key === 'Escape') { setState(gameState === 'playing' ? 'paused' : 'playing'); }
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
                      const sTxt = 'SHARDS ' + score;
                      const bTxt = 'PEAK ' + best;
                      const lTxt = gameState === 'paused' ? 'PAUSED' : ('SECTOR ' + level);
                      if (scoreEl && sTxt !== lastScoreTxt) { scoreEl.textContent = sTxt; lastScoreTxt = sTxt; }
                      if (bestEl && bTxt !== lastBestTxt) { bestEl.textContent = bTxt; lastBestTxt = bTxt; }
                      if (levelEl && lTxt !== lastLevelTxt) { levelEl.textContent = lTxt; lastLevelTxt = lTxt; }
                    }
                    updateHud();
                    let __prevNow = performance.now();

                    function loop(nowArg) {
                      const now = typeof nowArg === 'number' ? nowArg : performance.now();
                      const dt = Math.max(0.001, Math.min(0.05, (now - __prevNow) / 1000 || 0.016));
                      __prevNow = now;
                      const curW = window.innerWidth || 0, curH = window.innerHeight || 0;
                      if (curW > 0 && curH > 0 && (Math.max(240, Math.round(curW)) !== stageW || Math.max(240, Math.round(curH)) !== stageH)) {
                        resizeStage(false);
                      }

                      if (gameState === 'playing') {
                        let moveDir = (keys.right ? 1 : 0) - (keys.left ? 1 : 0);
                        const stickX = Number(window.__aioStickX || 0);
                        if (Math.abs(stickX) > 0.08) moveDir = stickX;
                        if (moveDir !== 0) paddle.x += moveDir * paddle.speed * dt;
                        paddle.x = Math.max(paddle.w / 2, Math.min(stageW - paddle.w / 2, paddle.x));

                        orb.x += orb.vx * dt; orb.y += orb.vy * dt;
                        if (orb.x < orb.r) { orb.x = orb.r; orb.vx = Math.abs(orb.vx); playTone(320, 0.04); }
                        if (orb.x > stageW - orb.r) { orb.x = stageW - orb.r; orb.vx = -Math.abs(orb.vx); playTone(320, 0.04); }
                        if (orb.y < orb.r) { orb.y = orb.r; orb.vy = Math.abs(orb.vy); playTone(320, 0.04); }

                        if (orb.y + orb.r >= paddle.y && orb.y - orb.r <= paddle.y + paddle.h &&
                            orb.x >= paddle.x - paddle.w / 2 - 4 && orb.x <= paddle.x + paddle.w / 2 + 4 && orb.vy > 0) {
                          const offset = (orb.x - paddle.x) / (paddle.w / 2);
                          orb.vx = offset * (264 + level * 15);
                          orb.vy = -Math.min(410, Math.abs(orb.vy) * 1.02 + (keys.up ? 28 : 0));
                          pulse = 1.0; playTone(440, 0.06);
                        }

                        let remaining = 0, scoreChanged = false;
                        for (let i = 0; i < bricks.length; i++) {
                          const b = bricks[i];
                          if (!b.alive) continue;
                          remaining++;
                          if (orb.x + orb.r > b.x && orb.x - orb.r < b.x + b.w &&
                              orb.y + orb.r > b.y && orb.y - orb.r < b.y + b.h) {
                            b.alive = false; orb.vy *= -1; score += 15; scoreChanged = true; shake = 4;
                            spawnBurst(b.x + b.w / 2, b.y + b.h / 2, b.hue);
                            playTone(620 + (i % 5) * 40, 0.07);
                            remaining--;
                          }
                        }
                        if (remaining === 0) {
                          level++; scoreChanged = true;
                          orb = { x: paddle.x, y: Math.round(stageH * 0.54), vx: 168, vy: -(204 + level * 12), r: orb.r };
                          initBricks();
                        }
                        if (orb.y > stageH + 22) {
                          score = Math.max(0, score - 10); scoreChanged = true; shake = 6;
                          orb = { x: stageW * 0.5, y: Math.round(stageH * 0.54), vx: (Math.random() > 0.5 ? 156 : -156), vy: -192, r: orb.r };
                        }
                        if (scoreChanged) updateHud();
                      }

                      ctx.save();
                      if (shake > 0.2) {
                        ctx.translate((Math.random() - 0.5) * shake, (Math.random() - 0.5) * shake);
                        shake *= Math.exp(-10 * dt);
                      }
                      const bgGrad = ctx.createRadialGradient(stageW * 0.5, stageH * 0.24, 16, stageW * 0.5, stageH * 0.5, stageH * 0.85);
                      bgGrad.addColorStop(0, '#162544');
                      bgGrad.addColorStop(1, '#070B14');
                      ctx.fillStyle = bgGrad;
                      ctx.fillRect(0, 0, stageW, stageH);

                      ctx.strokeStyle = 'rgba(91, 155, 255, 0.07)';
                      ctx.lineWidth = 1;
                      ctx.beginPath();
                      for (let g = 34; g < stageW; g += 34) { ctx.moveTo(g, 0); ctx.lineTo(g, stageH); }
                      for (let g = 38; g < stageH; g += 38) { ctx.moveTo(0, g); ctx.lineTo(stageW, g); }
                      ctx.stroke();

                      for (let i = 0; i < bricks.length; i++) {
                        const b = bricks[i];
                        if (!b.alive) continue;
                        ctx.fillStyle = b.hue;
                        ctx.beginPath();
                        if (ctx.roundRect) ctx.roundRect(b.x, b.y, b.w, b.h, 5); else ctx.rect(b.x, b.y, b.w, b.h);
                        ctx.fill();
                      }

                      if (particles.length > 0) {
                        for (let i = particles.length - 1; i >= 0; i--) {
                          const p = particles[i];
                          p.x += p.vx * dt; p.y += p.vy * dt; p.life -= dt * 3.0;
                          if (p.life <= 0) { particles.splice(i, 1); continue; }
                          ctx.globalAlpha = p.life; ctx.fillStyle = p.col;
                          ctx.beginPath(); ctx.arc(p.x, p.y, 2.5, 0, Math.PI * 2); ctx.fill();
                        }
                        ctx.globalAlpha = 1;
                      }

                      ctx.fillStyle = pulse > 0.1 ? '#E0F2FE' : '#38BDF8';
                      ctx.beginPath();
                      if (ctx.roundRect) ctx.roundRect(paddle.x - paddle.w / 2, paddle.y, paddle.w, paddle.h, 6);
                      else ctx.rect(paddle.x - paddle.w / 2, paddle.y, paddle.w, paddle.h);
                      ctx.fill();
                      pulse *= Math.exp(-7.5 * dt);

                      ctx.fillStyle = 'rgba(56, 189, 248, 0.22)';
                      ctx.beginPath(); ctx.arc(orb.x, orb.y, orb.r * 2.5, 0, Math.PI * 2); ctx.fill();
                      ctx.fillStyle = '#FFFFFF';
                      ctx.beginPath(); ctx.arc(orb.x, orb.y, orb.r * 0.78, 0, Math.PI * 2); ctx.fill();
                      ctx.restore();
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
                    <div class="orb">
                      <svg width="34" height="34" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"><polygon points="12 2 21 12 12 22 3 12 12 2"/><circle cx="12" cy="12" r="3"/></svg>
                    </div>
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
