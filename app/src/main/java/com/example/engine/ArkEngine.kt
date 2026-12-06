package com.example.engine

enum class ArkCategory(val label: String) {
    GAME("Arcade Game"),
    OPEN_WORLD("Open World"),
    VISUAL_NOVEL("Interactive Story"),
    MINI_APP("Micro-App"),
    MOTION_GRAPHIC("Motion Art"),
    GEOMETRY("Geometry Sketch")
}

data class ArkProject(
    val id: String = "ark_${System.currentTimeMillis()}",
    val title: String,
    val description: String,
    val category: ArkCategory,
    val htmlContent: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

object ArkEngineBuilder {

    const val ARK_ORIGIN_BASE_URL = "https://aio.ark.local/"

    private const val ARK_RUNTIME_SHIM = """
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
            console.error('[Ark Runtime] ' + (e.message || 'Script error') + ' (L' + (e.lineno || 0) + ')');
          });
          window.addEventListener('unhandledrejection', function(e) {
            var reason = e.reason ? (e.reason.message || String(e.reason)) : 'Promise rejected';
            console.error('[Ark Async] ' + reason);
          });
        })();
        </script>
        <script>
        ${ArkSdkCatalog.BUNDLED_ARK_SDK_JS}
        </script>
    """

    private const val ARK_TOUCH_RESET_STYLE = """
        <style>
          html, body { touch-action: none; -webkit-user-select: none; user-select: none; overscroll-behavior: none; }
          canvas { touch-action: none; }
        </style>
    """

    fun parseCategory(raw: String): ArkCategory = when (raw.trim().lowercase()) {
        "open_world", "openworld", "sandbox", "gta", "rpg", "3d" -> ArkCategory.OPEN_WORLD
        "game", "arcade", "arcade_game" -> ArkCategory.GAME
        "story", "novel", "visual_novel" -> ArkCategory.VISUAL_NOVEL
        "app", "mini_app", "widget", "tool" -> ArkCategory.MINI_APP
        "geometry", "math", "plot" -> ArkCategory.GEOMETRY
        else -> ArkCategory.MOTION_GRAPHIC
    }

    fun buildHtmlBundle(
        kindRaw: String,
        title: String,
        subtitle: String,
        rawCode: String,
        langHint: String = ""
    ): ArkProject {
        val category = parseCategory(kindRaw)
        val cleanTitle = title.trim().ifBlank { category.label }
        val cleanSubtitle = subtitle.trim().ifBlank { "${category.label} · Ark Creation Engine" }
        val trimmedCode = rawCode.trim()
        val isTs = langHint.equals("ts", ignoreCase = true) ||
            langHint.equals("typescript", ignoreCase = true) ||
            ArkAuditEngine.looksLikeTypeScriptOrSdk(trimmedCode)
        if (isTs && trimmedCode.isNotBlank()) {
            return buildTypeScriptBundle(
                kindRaw = kindRaw,
                title = cleanTitle,
                subtitle = subtitle.trim().ifBlank { "TypeScript @aio/* · Ark Engine" },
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
        return ArkProject(
            title = cleanTitle,
            description = cleanSubtitle,
            category = category,
            htmlContent = html
        )
    }

    fun buildTypeScriptBundle(
        kindRaw: String = "game",
        title: String,
        subtitle: String = "TypeScript @aio/* · Ark Engine",
        tsCode: String
    ): ArkProject {
        val category = parseCategory(kindRaw)
        val cleanTitle = title.trim().ifBlank { "TypeScript Ark Stage" }
        val cleanSubtitle = subtitle.trim().ifBlank { "TypeScript @aio/* · Ark Engine" }
        val audit = ArkAuditEngine.auditTypeScript(tsCode)
        val jsCode = audit.transpiledJsPreview
        val html = wrapSnippetInArkShell(
            title = cleanTitle,
            snippet = jsCode,
            isPureJs = true,
            isGame = category == ArkCategory.GAME || category == ArkCategory.OPEN_WORLD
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

    private fun ensureRuntimeInstrumented(fullHtml: String, category: ArkCategory): String {
        if (fullHtml.contains("__aioDispatchKey")) return fullHtml
        val touchMeta = if (category == ArkCategory.GAME || category == ArkCategory.OPEN_WORLD) ARK_TOUCH_RESET_STYLE else ""
        val viewportMeta = if (!fullHtml.contains("name=\"viewport\"", ignoreCase = true) &&
            !fullHtml.contains("name='viewport'", ignoreCase = true)
        ) {
            """<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">"""
        } else ""
        val injection = "$viewportMeta\n$touchMeta\n$ARK_RUNTIME_SHIM"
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
        isGame: Boolean
    ): String {
        val touchCss = if (isGame) "touch-action: none; overscroll-behavior: none; user-select: none; -webkit-user-select: none;" else ""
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
        return """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
            <title>$title</title>
            <style>
              * { box-sizing: border-box; }
              html, body {
                margin: 0;
                padding: 0;
                background: #0B0D12;
                color: #F1F5F9;
                font-family: -apple-system, BlinkMacSystemFont, sans-serif;
                height: 100%;
                width: 100%;
                overflow: hidden;
                display: flex;
                flex-direction: column;
                align-items: center;
                justify-content: center;
                $touchCss
              }
              canvas {
                background: #0E121B;
                width: 100%;
                height: 100%;
                max-width: 100vw;
                max-height: 100vh;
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
            $ARK_RUNTIME_SHIM
            </head>
            <body>
            $bodyPayload
            </body>
            </html>
        """.trimIndent()
    }

    fun generateDefaultProject(category: ArkCategory, title: String): ArkProject {
        val safeTitle = title.ifBlank { category.label }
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
                $ARK_RUNTIME_SHIM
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
                    const ctx = canvas.getContext('2d');
                    let score = 0;
                    let best = 0;
                    try { best = Number(localStorage.getItem('aio_ark_best_score') || '0') || 0; } catch (_) {}
                    let level = 1;
                    let paused = false;
                    let keys = { left: false, right: false, up: false };
                    let paddle = { x: 180, y: 520, w: 86, h: 12, speed: 7.0 };
                    let orb = { x: 180, y: 320, vx: 3.1, vy: -3.7, r: 9 };
                    let bricks = [];
                    let particles = [];
                    let pulse = 0;

                    function layoutBricks(preserveAlive) {
                      const prev = preserveAlive ? bricks.map((b) => b.alive) : [];
                      bricks = [];
                      const cols = Math.max(5, Math.min(9, Math.floor(canvas.width / 58)));
                      const rows = 3 + Math.min(3, level - 1);
                      const gap = Math.max(5, Math.round(canvas.width * 0.016));
                      const padX = Math.max(12, Math.round(canvas.width * 0.04));
                      const bw = (canvas.width - padX * 2 - gap * (cols - 1)) / cols;
                      const bh = Math.max(13, Math.min(22, Math.round(canvas.height * 0.028)));
                      const startY = Math.max(46, Math.round(canvas.height * 0.11));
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

                    function resizeStage(isInitial) {
                      const w = Math.max(240, Math.round(window.innerWidth || 360));
                      const h = Math.max(240, Math.round(window.innerHeight || 640));
                      const rx = canvas.width > 0 ? paddle.x / canvas.width : 0.5;
                      canvas.width = w;
                      canvas.height = h;
                      paddle.w = Math.max(68, Math.min(130, Math.round(w * 0.24)));
                      paddle.h = Math.max(10, Math.min(15, Math.round(h * 0.018)));
                      paddle.y = Math.round(h * 0.80);
                      paddle.x = Math.max(paddle.w / 2, Math.min(w - paddle.w / 2, rx * w));
                      paddle.speed = Math.max(5.5, w * 0.019);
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
                        const a = (Math.PI * 2 * i) / 8;
                        particles.push({ x, y, vx: Math.cos(a) * 2.4, vy: Math.sin(a) * 2.4, life: 1.0, col });
                      }
                    }

                    function movePaddleTo(clientX) {
                      const rect = canvas.getBoundingClientRect();
                      const scaleX = canvas.width / rect.width;
                      paddle.x = Math.max(paddle.w / 2, Math.min(canvas.width - paddle.w / 2, (clientX - rect.left) * scaleX));
                    }
                    canvas.addEventListener('touchstart', (e) => { e.preventDefault(); if (e.touches && e.touches.length) movePaddleTo(e.touches[0].clientX); }, { passive: false });
                    canvas.addEventListener('touchmove', (e) => { e.preventDefault(); if (e.touches && e.touches.length) movePaddleTo(e.touches[0].clientX); }, { passive: false });
                    canvas.addEventListener('pointermove', (e) => { if (e.buttons > 0 || e.pointerType === 'mouse') movePaddleTo(e.clientX); });

                    window.addEventListener('keydown', (e) => {
                      if (e.key === 'ArrowLeft' || e.key === 'a' || e.key === 'A') keys.left = true;
                      if (e.key === 'ArrowRight' || e.key === 'd' || e.key === 'D') keys.right = true;
                      if (e.key === 'ArrowUp' || e.key === 'w' || e.key === 'W') keys.up = true;
                      if (e.key === ' ') { orb.vy *= 1.08; pulse = 1.0; }
                      if (e.key === 'Enter') { paused = !paused; }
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
                      document.getElementById('scoreLbl').innerText = 'SCORE ' + score;
                      document.getElementById('bestLbl').innerText = 'BEST ' + best;
                      document.getElementById('levelLbl').innerText = paused ? 'PAUSED' : ('LVL ' + level);
                    }
                    let __fpsFrames = 0, __fpsLast = performance.now();

                    function loop() {
                      if (!paused) {
                        if (keys.left) paddle.x -= paddle.speed;
                        if (keys.right) paddle.x += paddle.speed;
                        paddle.x = Math.max(paddle.w / 2, Math.min(canvas.width - paddle.w / 2, paddle.x));

                        orb.x += orb.vx;
                        orb.y += orb.vy;
                        if (orb.x < orb.r) { orb.x = orb.r; orb.vx = Math.abs(orb.vx); }
                        if (orb.x > canvas.width - orb.r) { orb.x = canvas.width - orb.r; orb.vx = -Math.abs(orb.vx); }
                        if (orb.y < orb.r) { orb.y = orb.r; orb.vy = Math.abs(orb.vy); }

                        if (orb.y + orb.r >= paddle.y && orb.y - orb.r <= paddle.y + paddle.h &&
                            orb.x >= paddle.x - paddle.w / 2 - 4 && orb.x <= paddle.x + paddle.w / 2 + 4 && orb.vy > 0) {
                          const offset = (orb.x - paddle.x) / (paddle.w / 2);
                          orb.vx = offset * (4.4 + level * 0.25);
                          orb.vy = -Math.min(6.6, Math.abs(orb.vy) * 1.02 + (keys.up ? 0.45 : 0));
                          pulse = 1.0;
                        }

                        let remaining = 0;
                        for (const b of bricks) {
                          if (!b.alive) continue;
                          remaining++;
                          if (orb.x + orb.r > b.x && orb.x - orb.r < b.x + b.w &&
                              orb.y + orb.r > b.y && orb.y - orb.r < b.y + b.h) {
                            b.alive = false;
                            orb.vy *= -1;
                            score += 15;
                            spawnBurst(b.x + b.w / 2, b.y + b.h / 2, b.hue);
                            remaining--;
                          }
                        }
                        if (remaining === 0) {
                          level++;
                          orb = { x: paddle.x, y: Math.round(canvas.height * 0.54), vx: 2.8, vy: -(3.4 + level * 0.2), r: orb.r };
                          initBricks();
                        }

                        if (orb.y > canvas.height + 22) {
                          score = Math.max(0, score - 10);
                          orb = { x: canvas.width * 0.5, y: Math.round(canvas.height * 0.52), vx: (Math.random() > 0.5 ? 2.6 : -2.6), vy: -3.2, r: orb.r };
                        }
                      }

                      ctx.fillStyle = '#0B101B';
                      ctx.fillRect(0, 0, canvas.width, canvas.height);

                      ctx.strokeStyle = 'rgba(91, 155, 255, 0.08)';
                      ctx.lineWidth = 1;
                      for (let g = 34; g < canvas.width; g += 34) {
                        ctx.beginPath(); ctx.moveTo(g, 0); ctx.lineTo(g, canvas.height); ctx.stroke();
                      }
                      for (let g = 38; g < canvas.height; g += 38) {
                        ctx.beginPath(); ctx.moveTo(0, g); ctx.lineTo(canvas.width, g); ctx.stroke();
                      }

                      for (const b of bricks) {
                        if (!b.alive) continue;
                        ctx.fillStyle = b.hue;
                        ctx.beginPath();
                        if (ctx.roundRect) ctx.roundRect(b.x, b.y, b.w, b.h, 5);
                        else ctx.rect(b.x, b.y, b.w, b.h);
                        ctx.fill();
                      }

                      for (let i = particles.length - 1; i >= 0; i--) {
                        const p = particles[i];
                        p.x += p.vx; p.y += p.vy; p.life -= 0.05;
                        if (p.life <= 0) { particles.splice(i, 1); continue; }
                        ctx.globalAlpha = p.life;
                        ctx.fillStyle = p.col;
                        ctx.beginPath(); ctx.arc(p.x, p.y, 2.5, 0, Math.PI * 2); ctx.fill();
                        ctx.globalAlpha = 1;
                      }

                      ctx.fillStyle = pulse > 0.1 ? '#DCEBFF' : '#5B9BFF';
                      ctx.beginPath();
                      if (ctx.roundRect) ctx.roundRect(paddle.x - paddle.w / 2, paddle.y, paddle.w, paddle.h, 6);
                      else ctx.rect(paddle.x - paddle.w / 2, paddle.y, paddle.w, paddle.h);
                      ctx.fill();
                      pulse *= 0.88;

                      const grad = ctx.createRadialGradient(orb.x, orb.y, 1, orb.x, orb.y, orb.r * 3.0);
                      grad.addColorStop(0, '#FFFFFF');
                      grad.addColorStop(0.45, '#5B9BFF');
                      grad.addColorStop(1, 'rgba(91,155,255,0)');
                      ctx.fillStyle = grad;
                      ctx.beginPath(); ctx.arc(orb.x, orb.y, orb.r * 3.0, 0, Math.PI * 2); ctx.fill();

                      ctx.fillStyle = '#FFFFFF';
                      ctx.beginPath(); ctx.arc(orb.x, orb.y, orb.r * 0.68, 0, Math.PI * 2); ctx.fill();

                      updateHud();
                      __fpsFrames++;
                      const __now = performance.now();
                      if (__now - __fpsLast >= 700) {
                        console.log('__AIO_FPS__:' + Math.round((__fpsFrames * 1000) / (__now - __fpsLast)));
                        __fpsFrames = 0; __fpsLast = __now;
                      }
                      requestAnimationFrame(loop);
                    }
                    loop();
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
                $ARK_RUNTIME_SHIM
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
                $ARK_RUNTIME_SHIM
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
                $ARK_RUNTIME_SHIM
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
            description = "${category.label} · Ark Creation Engine",
            category = category,
            htmlContent = html
        )
    }
}
