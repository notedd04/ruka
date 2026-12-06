package com.example.engine

object ArkSdkCatalog {

    val KNOWN_EXPORTS: Map<String, Set<String>> = mapOf(
        "@aio/motion" to setOf(
            "spring", "stepSpring", "easeOutExpo", "easeInOutCubic", "clamp", "lerp", "stagger"
        ),
        "@aio/svg" to setOf(
            "svgEl", "pathBuilder", "glowFilter", "ringPath"
        ),
        "@aio/game" to setOf(
            "createStage", "createInput", "createCamera", "loop",
            "aabb", "circleHit", "drawHud", "drawMinimap",
            "createStateMachine", "saveSlot", "loadSlot", "listSlots"
        ),
        "@aio/physics" to setOf(
            "createWorld", "addBody", "stepWorld", "applyImpulse",
            "createSpatialGrid", "createVehicle", "stepVehicle",
            "resolveCircleRect", "raycastRects"
        ),
        "@aio/world" to setOf(
            "createSeededRng", "createCityMap", "drawCity25D", "getRoadWaypoint"
        ),
        "@aio/audio" to setOf(
            "createAudio", "playSfx", "setEngineRpm", "setMuted"
        ),
        "@aio/fx" to setOf(
            "createParticles", "emitBurst", "stepParticles", "drawParticles",
            "createScreenShake", "triggerShake", "drawDayNightOverlay"
        ),
        "@aio/net" to setOf(
            "createRoom"
        )
    )

    const val BUNDLED_ARK_SDK_JS: String = """
(function() {
  if (window.__aioModules) return;

  function clamp(v, min, max) {
    return Math.max(min, Math.min(max, v));
  }
  function lerp(a, b, t) {
    return a + (b - a) * clamp(t, 0, 1);
  }
  function easeOutExpo(t) {
    var x = clamp(t, 0, 1);
    return x === 1 ? 1 : 1 - Math.pow(2, -10 * x);
  }
  function easeInOutCubic(t) {
    var x = clamp(t, 0, 1);
    return x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2;
  }
  function spring(stiffness, damping, initial) {
    return {
      value: typeof initial === 'number' ? initial : 0,
      velocity: 0,
      stiffness: typeof stiffness === 'number' ? stiffness : 220,
      damping: typeof damping === 'number' ? damping : 22
    };
  }
  function stepSpring(state, target, dt) {
    var safeDt = clamp(dt || 0.016, 0.001, 0.05);
    var force = (target - state.value) * state.stiffness;
    state.velocity = (state.velocity + force * safeDt) * Math.max(0, 1 - state.damping * safeDt);
    state.value += state.velocity * safeDt;
    return state.value;
  }
  function stagger(index, delayMs) {
    return Math.max(0, index) * (typeof delayMs === 'number' ? delayMs : 45);
  }

  function svgEl(tag, attrs) {
    var el = document.createElementNS('http://www.w3.org/2000/svg', tag);
    if (attrs) {
      var keys = Object.keys(attrs);
      for (var i = 0; i < keys.length; i++) {
        el.setAttribute(keys[i], String(attrs[keys[i]]));
      }
    }
    return el;
  }
  function pathBuilder() {
    var cmds = [];
    return {
      moveTo: function(x, y) { cmds.push('M' + x + ' ' + y); return this; },
      lineTo: function(x, y) { cmds.push('L' + x + ' ' + y); return this; },
      quadTo: function(cx, cy, x, y) { cmds.push('Q' + cx + ' ' + cy + ' ' + x + ' ' + y); return this; },
      close: function() { cmds.push('Z'); return this; },
      build: function() { return cmds.join(' '); }
    };
  }
  function glowFilter(id, stdDev) {
    var f = svgEl('filter', { id: id || 'aioGlow', x: '-40%', y: '-40%', width: '180%', height: '180%' });
    f.appendChild(svgEl('feGaussianBlur', { stdDeviation: String(stdDev || 4), result: 'blur' }));
    var merge = svgEl('feMerge');
    merge.appendChild(svgEl('feMergeNode', { in: 'blur' }));
    merge.appendChild(svgEl('feMergeNode', { in: 'SourceGraphic' }));
    f.appendChild(merge);
    return f;
  }
  function ringPath(cx, cy, r, startRad, endRad) {
    var x1 = cx + Math.cos(startRad) * r;
    var y1 = cy + Math.sin(startRad) * r;
    var x2 = cx + Math.cos(endRad) * r;
    var y2 = cy + Math.sin(endRad) * r;
    var large = Math.abs(endRad - startRad) > Math.PI ? 1 : 0;
    return 'M' + x1 + ' ' + y1 + ' A' + r + ' ' + r + ' 0 ' + large + ' 1 ' + x2 + ' ' + y2;
  }

  // ---- @aio/game ----
  function createStage(canvasId, opts) {
    var o = opts || {};
    var fullscreen = o.fullscreen === true || (!o.width && !o.height);
    var maxDpr = typeof o.maxDpr === 'number' ? Math.min(o.maxDpr, 2) : 1.5;
    var activeDpr = Math.min(window.devicePixelRatio || 1, maxDpr);
    var canvas = document.getElementById(canvasId || 'gameCanvas');
    if (!canvas) {
      canvas = document.createElement('canvas');
      canvas.id = canvasId || 'gameCanvas';
      document.body.appendChild(canvas);
    }
    var ctx = canvas.getContext('2d', { alpha: o.alpha === true });
    var stage = { canvas: canvas, ctx: ctx, width: 340, height: 380, dpr: activeDpr, resize: null };
    function readViewport() {
      var rect = canvas.getBoundingClientRect ? canvas.getBoundingClientRect() : null;
      var parent = canvas.parentElement;
      var pw = parent ? parent.clientWidth : 0;
      var ph = parent ? parent.clientHeight : 0;
      var dw = document.documentElement ? document.documentElement.clientWidth : 0;
      var dh = document.documentElement ? document.documentElement.clientHeight : 0;
      var w = window.innerWidth || (rect && rect.width > 0 ? rect.width : 0) || pw || dw || 360;
      var h = window.innerHeight || (rect && rect.height > 0 ? rect.height : 0) || ph || dh || 480;
      return { w: Math.max(200, Math.round(w)), h: Math.max(180, Math.round(h)) };
    }
    function applySize(forcedDpr) {
      if (typeof forcedDpr === 'number' && forcedDpr >= 0.75) {
        activeDpr = Math.min(forcedDpr, maxDpr);
      }
      var vp = fullscreen ? readViewport() : { w: o.width || 340, h: o.height || 380 };
      var logicalW = vp.w;
      var logicalH = vp.h;
      var targetW = fullscreen ? Math.floor(logicalW * activeDpr) : logicalW;
      var targetH = fullscreen ? Math.floor(logicalH * activeDpr) : logicalH;
      if (stage.width === logicalW && stage.height === logicalH && canvas.width === targetW && canvas.height === targetH && stage.dpr === activeDpr) {
        return;
      }
      stage.width = logicalW;
      stage.height = logicalH;
      stage.dpr = activeDpr;
      if (fullscreen) {
        canvas.style.width = logicalW + 'px';
        canvas.style.height = logicalH + 'px';
        canvas.style.borderRadius = '0';
        canvas.style.border = 'none';
        canvas.style.maxHeight = '100vh';
        canvas.width = targetW;
        canvas.height = targetH;
        if (ctx) ctx.setTransform(activeDpr, 0, 0, activeDpr, 0, 0);
      } else {
        canvas.width = targetW;
        canvas.height = targetH;
        if (ctx) ctx.setTransform(1, 0, 0, 1, 0, 0);
      }
    }
    stage.resize = applySize;
    applySize();
    if (fullscreen) {
      window.__aioActiveStage = stage;
      window.addEventListener('resize', function() { applySize(); });
      if (typeof ResizeObserver !== 'undefined') {
        try {
          var ro = new ResizeObserver(function() { applySize(); });
          if (canvas.parentElement) ro.observe(canvas.parentElement);
          else if (document.documentElement) ro.observe(document.documentElement);
        } catch (_) {}
      }
      if (typeof requestAnimationFrame === 'function') {
        requestAnimationFrame(function() { applySize(); });
      }
    }
    return stage;
  }

  function createCamera(x, y, zoom) {
    return {
      x: x || 0,
      y: y || 0,
      zoom: zoom || 1,
      follow: function(tx, ty, dt, stiffness, leadX, leadY) {
        var s = 1 - Math.exp(-(stiffness || 7) * clamp(dt || 0.016, 0.001, 0.05));
        this.x += ((tx + (leadX || 0)) - this.x) * s;
        this.y += ((ty + (leadY || 0)) - this.y) * s;
      },
      worldToScreen: function(wx, wy, viewW, viewH) {
        return {
          x: (wx - this.x) * this.zoom + viewW * 0.5,
          y: (wy - this.y) * this.zoom + viewH * 0.5
        };
      },
      begin: function(ctx, viewW, viewH, shakeX, shakeY) {
        ctx.save();
        ctx.translate(viewW * 0.5 + (shakeX || 0), viewH * 0.5 + (shakeY || 0));
        ctx.scale(this.zoom, this.zoom);
        ctx.translate(-this.x, -this.y);
      },
      end: function(ctx) {
        ctx.restore();
      }
    };
  }

  function createInput(canvas) {
    var state = {
      left: false, right: false, up: false, down: false,
      action: false, sprint: false, interact: false, brake: false,
      map: false, pause: false, horn: false,
      stickX: 0, stickY: 0,
      pointerX: null, pointerY: null, active: false,
      justPressed: {},
      consumePress: function(name) {
        if (this.justPressed[name]) {
          this.justPressed[name] = false;
          return true;
        }
        return false;
      }
    };
    window.__aioInputRef = state;
    function syncStick() {
      var ax = Number(window.__aioStickX || 0);
      var ay = Number(window.__aioStickY || 0);
      state.stickX = clamp(ax, -1, 1);
      state.stickY = clamp(ay, -1, 1);
    }
    window.addEventListener('aio-stick', syncStick);

    function updatePointer(clientX, clientY) {
      if (!canvas) return;
      var rect = canvas.getBoundingClientRect();
      if (rect.width <= 0 || rect.height <= 0) return;
      var logicalW = parseFloat(canvas.style.width) || canvas.width;
      var logicalH = parseFloat(canvas.style.height) || canvas.height;
      state.pointerX = ((clientX - rect.left) / rect.width) * logicalW;
      state.pointerY = ((clientY - rect.top) / rect.height) * logicalH;
    }
    if (canvas) {
      canvas.addEventListener('touchstart', function(e) {
        e.preventDefault();
        state.active = true;
        if (e.touches && e.touches[0]) updatePointer(e.touches[0].clientX, e.touches[0].clientY);
      }, { passive: false });
      canvas.addEventListener('touchmove', function(e) {
        e.preventDefault();
        if (e.touches && e.touches[0]) updatePointer(e.touches[0].clientX, e.touches[0].clientY);
      }, { passive: false });
      canvas.addEventListener('touchend', function() { state.active = false; });
      canvas.addEventListener('pointerdown', function(e) { state.active = true; updatePointer(e.clientX, e.clientY); });
      canvas.addEventListener('pointermove', function(e) { if (state.active || e.buttons > 0) updatePointer(e.clientX, e.clientY); });
      canvas.addEventListener('pointerup', function() { state.active = false; });
    }
    function setKey(key, down) {
      var k = String(key || '').toLowerCase();
      function flag(name) {
        if (down && !state[name]) state.justPressed[name] = true;
        state[name] = down;
      }
      if (k === 'arrowleft' || k === 'a') flag('left');
      if (k === 'arrowright' || k === 'd') flag('right');
      if (k === 'arrowup' || k === 'w') flag('up');
      if (k === 'arrowdown' || k === 's') flag('down');
      if (k === ' ' || k === 'enter') { flag('action'); if (k === ' ') flag('brake'); }
      if (k === 'shift') flag('sprint');
      if (k === 'e' || k === 'f') flag('interact');
      if (k === 'm' || k === 'tab') flag('map');
      if (k === 'escape' || k === 'p') flag('pause');
      if (k === 'h') flag('horn');
    }
    window.addEventListener('keydown', function(e) { setKey(e.key, true); });
    window.addEventListener('keyup', function(e) { setKey(e.key, false); });
    return state;
  }

  function loop(stepFn, opts) {
    var running = true;
    var last = performance.now();
    var fpsFrames = 0;
    var fpsLast = last;
    var currentFps = 60;
    var fixedStep = opts && opts.fixedStep ? opts.fixedStep : 0;
    var accum = 0;
    function frame(now) {
      if (!running) return;
      var rawDt = (now - last) / 1000;
      last = now;
      var dt = clamp(rawDt, 0.001, 0.05);
      fpsFrames++;
      if (now - fpsLast >= 600) {
        currentFps = Math.round((fpsFrames * 1000) / Math.max(1, now - fpsLast));
        fpsFrames = 0;
        fpsLast = now;
        window.__aioFps = currentFps;
        if (currentFps < 40 && window.__aioActiveStage && window.__aioActiveStage.dpr > 1.0 && window.__aioActiveStage.resize) {
          window.__aioActiveStage.resize(1.0);
        }
        if (typeof console !== 'undefined' && console.debug) {
          console.debug('__AIO_FPS__:' + currentFps);
        }
      }
      try {
        if (fixedStep > 0) {
          accum += dt;
          var guard = 0;
          while (accum >= fixedStep && guard < 4) {
            stepFn(fixedStep, now / 1000, currentFps);
            accum -= fixedStep;
            guard++;
          }
        } else {
          stepFn(dt, now / 1000, currentFps);
        }
      } catch (err) {
        running = false;
        console.error('[Ark Loop] ' + (err && err.message ? err.message : String(err)));
        return;
      }
      requestAnimationFrame(frame);
    }
    requestAnimationFrame(frame);
    return {
      stop: function() { running = false; },
      fps: function() { return currentFps; }
    };
  }

  function aabb(a, b) {
    return a.x < b.x + b.w && a.x + a.w > b.x && a.y < b.y + b.h && a.y + a.h > b.y;
  }
  function circleHit(a, b) {
    var dx = a.x - b.x;
    var dy = a.y - b.y;
    var r = (a.r || 8) + (b.r || 8);
    return dx * dx + dy * dy <= r * r;
  }
  function drawHud(ctx, leftText, rightText) {
    var w = parseFloat(ctx.canvas.style.width) || ctx.canvas.width;
    ctx.save();
    ctx.fillStyle = 'rgba(226, 232, 240, 0.94)';
    ctx.font = '600 12px -apple-system, sans-serif';
    ctx.textAlign = 'left';
    ctx.fillText(String(leftText || ''), 12, 22);
    if (rightText) {
      ctx.textAlign = 'right';
      ctx.fillText(String(rightText), w - 12, 22);
    }
    ctx.restore();
  }
  function drawMinimap(ctx, opts) {
    var x = opts.x || 12;
    var y = opts.y || 12;
    var size = opts.size || 96;
    var scale = opts.scale || 0.045;
    var cx = opts.centerX || 0;
    var cy = opts.centerY || 0;
    ctx.save();
    ctx.beginPath();
    if (opts.circular) {
      ctx.arc(x + size * 0.5, y + size * 0.5, size * 0.5, 0, Math.PI * 2);
    } else if (ctx.roundRect) {
      ctx.roundRect(x, y, size, size, 14);
    } else {
      ctx.rect(x, y, size, size);
    }
    ctx.fillStyle = 'rgba(8, 12, 20, 0.84)';
    ctx.fill();
    ctx.lineWidth = 1.5;
    ctx.strokeStyle = 'rgba(255, 255, 255, 0.22)';
    ctx.stroke();
    ctx.clip();
    var mx = x + size * 0.5;
    var my = y + size * 0.5;
    if (opts.rects) {
      ctx.fillStyle = 'rgba(148, 163, 184, 0.26)';
      for (var i = 0; i < opts.rects.length; i++) {
        var r = opts.rects[i];
        var rx = mx + (r.x - cx) * scale;
        var ry = my + (r.y - cy) * scale;
        var rw = r.w * scale;
        var rh = r.h * scale;
        if (rx + rw < x || rx > x + size || ry + rh < y || ry > y + size) continue;
        ctx.fillStyle = r.color || 'rgba(148, 163, 184, 0.26)';
        ctx.fillRect(rx, ry, rw, rh);
      }
    }
    if (opts.blips) {
      for (var j = 0; j < opts.blips.length; j++) {
        var b = opts.blips[j];
        var bx = mx + (b.x - cx) * scale;
        var by = my + (b.y - cy) * scale;
        if (b.pinToEdge) {
          var dx = bx - mx;
          var dy = by - my;
          var dist = Math.hypot(dx, dy);
          var maxR = size * 0.44;
          if (dist > maxR) {
            bx = mx + (dx / dist) * maxR;
            by = my + (dy / dist) * maxR;
          }
        }
        ctx.beginPath();
        ctx.arc(bx, by, b.r || 3, 0, Math.PI * 2);
        ctx.fillStyle = b.color || '#FACC15';
        ctx.fill();
      }
    }
    // Player chevron
    ctx.translate(mx, my);
    ctx.rotate((opts.playerAngle || 0) + Math.PI * 0.5);
    ctx.fillStyle = '#FFFFFF';
    ctx.beginPath();
    ctx.moveTo(0, -5);
    ctx.lineTo(4, 4);
    ctx.lineTo(0, 2);
    ctx.lineTo(-4, 4);
    ctx.closePath();
    ctx.fill();
    ctx.restore();
  }
  function createStateMachine(initial, states) {
    var current = initial;
    return {
      get current() { return current; },
      transition: function(next, payload) {
        if (current === next) return;
        if (states[current] && states[current].exit) states[current].exit(payload);
        current = next;
        if (states[current] && states[current].enter) states[current].enter(payload);
      },
      update: function(dt, elapsed) {
        if (states[current] && states[current].update) states[current].update(dt, elapsed);
      }
    };
  }
  function saveSlot(gameId, slot, data) {
    try {
      window.localStorage.setItem('aio_save_' + (gameId || 'game') + '_' + (slot || '0'), JSON.stringify(data));
      return true;
    } catch (_) { return false; }
  }
  function loadSlot(gameId, slot, fallback) {
    try {
      var raw = window.localStorage.getItem('aio_save_' + (gameId || 'game') + '_' + (slot || '0'));
      return raw ? JSON.parse(raw) : (fallback !== undefined ? fallback : null);
    } catch (_) { return fallback !== undefined ? fallback : null; }
  }
  function listSlots(gameId) {
    var prefix = 'aio_save_' + (gameId || 'game') + '_';
    var out = [];
    try {
      for (var i = 0; i < window.localStorage.length; i++) {
        var k = window.localStorage.key(i);
        if (k && k.indexOf(prefix) === 0) out.push(k.substring(prefix.length));
      }
    } catch (_) {}
    return out;
  }

  // ---- @aio/physics ----
  var MAX_WORLD_BODIES = 4096;
  function createWorld(gravityY, maxBodies) {
    return {
      gravityY: typeof gravityY === 'number' ? gravityY : 0,
      maxBodies: Math.min(MAX_WORLD_BODIES, Math.max(1, maxBodies || 512)),
      bodies: []
    };
  }
  function addBody(world, body) {
    if (!world || !world.bodies) return null;
    if (world.bodies.length >= world.maxBodies) {
      world.bodies.shift();
    }
    var item = Object.assign({ x: 0, y: 0, vx: 0, vy: 0, r: 8, mass: 1, restitution: 0.95, alive: true }, body || {});
    world.bodies.push(item);
    return item;
  }
  function applyImpulse(body, ix, iy) {
    if (!body) return;
    var m = Math.max(0.1, body.mass || 1);
    body.vx += ix / m;
    body.vy += iy / m;
  }
  function stepWorld(world, dt, bounds) {
    var safeDt = clamp(dt || 0.016, 0.001, 0.05);
    var list = world.bodies;
    for (var i = list.length - 1; i >= 0; i--) {
      var b = list[i];
      if (b.alive === false) { list.splice(i, 1); continue; }
      b.vy += world.gravityY * safeDt;
      b.x += b.vx * safeDt;
      b.y += b.vy * safeDt;
      if (bounds) {
        if (b.x - b.r < 0) { b.x = b.r; b.vx = Math.abs(b.vx) * b.restitution; }
        if (b.x + b.r > bounds.width) { b.x = bounds.width - b.r; b.vx = -Math.abs(b.vx) * b.restitution; }
        if (b.y - b.r < 0) { b.y = b.r; b.vy = Math.abs(b.vy) * b.restitution; }
        if (b.y + b.r > bounds.height) { b.y = bounds.height - b.r; b.vy = -Math.abs(b.vy) * b.restitution; }
      }
    }
  }
  function createSpatialGrid(cellSize) {
    var cs = Math.max(32, cellSize || 160);
    var invCs = 1 / cs;
    var cells = Object.create(null);
    var stamp = 1;
    function cellKey(gx, gy) {
      return ((gx & 0xFFFF) << 16) | (gy & 0xFFFF);
    }
    return {
      clear: function() { cells = Object.create(null); },
      insertRect: function(item) {
        var x0 = Math.floor(item.x * invCs);
        var y0 = Math.floor(item.y * invCs);
        var x1 = Math.floor((item.x + item.w) * invCs);
        var y1 = Math.floor((item.y + item.h) * invCs);
        for (var gx = x0; gx <= x1; gx++) {
          for (var gy = y0; gy <= y1; gy++) {
            var key = cellKey(gx, gy);
            var bucket = cells[key];
            if (!bucket) { bucket = []; cells[key] = bucket; }
            bucket.push(item);
          }
        }
      },
      queryCircle: function(cx, cy, r) {
        var x0 = Math.floor((cx - r) * invCs);
        var y0 = Math.floor((cy - r) * invCs);
        var x1 = Math.floor((cx + r) * invCs);
        var y1 = Math.floor((cy + r) * invCs);
        var seen = [];
        stamp = (stamp + 1) | 0;
        if (stamp === 0) stamp = 1;
        for (var gx = x0; gx <= x1; gx++) {
          for (var gy = y0; gy <= y1; gy++) {
            var bucket = cells[cellKey(gx, gy)];
            if (!bucket) continue;
            for (var i = 0; i < bucket.length; i++) {
              var it = bucket[i];
              if (it.__sgStamp !== stamp) {
                it.__sgStamp = stamp;
                seen.push(it);
              }
            }
          }
        }
        return seen;
      }
    };
  }
  function createVehicle(opts) {
    return Object.assign({
      x: 0, y: 0, vx: 0, vy: 0, angle: 0,
      length: 44, width: 22, r: 16,
      accel: 540, reverseAccel: 260, maxSpeed: 470,
      turnRate: 3.1, grip: 6.2, driftGrip: 1.9, drag: 1.15,
      color: '#E11D48', trim: '#111827', kind: 'coupe',
      hp: 100, maxHp: 100, speed: 0, drifting: false, occupied: false, siren: false
    }, opts || {});
  }
  function stepVehicle(v, ctrl, dt) {
    var safeDt = clamp(dt || 0.016, 0.001, 0.05);
    var fx = Math.cos(v.angle), fy = Math.sin(v.angle);
    var rx = -fy, ry = fx;
    var fwdSpeed = v.vx * fx + v.vy * fy;
    var latSpeed = v.vx * rx + v.vy * ry;
    var throttle = clamp(ctrl.throttle || 0, -1, 1);
    var steer = clamp(ctrl.steer || 0, -1, 1);
    var handbrake = !!ctrl.handbrake;
    var boost = ctrl.boost ? 1.38 : 1.0;

    if (throttle > 0) fwdSpeed += v.accel * throttle * boost * safeDt;
    else if (throttle < 0) fwdSpeed += (fwdSpeed > 25 ? v.accel * 1.35 : v.reverseAccel) * throttle * safeDt;

    var steerFactor = clamp(Math.abs(fwdSpeed) / 95, 0, 1) * (fwdSpeed >= -5 ? 1 : -1);
    v.angle += steer * v.turnRate * (handbrake ? 1.38 : 1.0) * steerFactor * safeDt;

    var dragRate = handbrake ? v.drag * 2.4 : v.drag;
    fwdSpeed *= Math.exp(-dragRate * safeDt);
    fwdSpeed = clamp(fwdSpeed, -v.maxSpeed * 0.42, v.maxSpeed * boost);

    var grip = handbrake ? v.driftGrip : v.grip;
    latSpeed *= Math.exp(-grip * safeDt);
    v.drifting = Math.abs(latSpeed) > 78 || (handbrake && Math.abs(fwdSpeed) > 120);

    var nfx = Math.cos(v.angle), nfy = Math.sin(v.angle);
    var nrx = -nfy, nry = nfx;
    v.vx = nfx * fwdSpeed + nrx * latSpeed;
    v.vy = nfy * fwdSpeed + nry * latSpeed;
    v.x += v.vx * safeDt;
    v.y += v.vy * safeDt;
    v.speed = Math.hypot(v.vx, v.vy);
    return v;
  }
  function resolveCircleRect(entity, rect, bounce) {
    var nearX = clamp(entity.x, rect.x, rect.x + rect.w);
    var nearY = clamp(entity.y, rect.y, rect.y + rect.h);
    var dx = entity.x - nearX;
    var dy = entity.y - nearY;
    var distSq = dx * dx + dy * dy;
    var r = entity.r || 12;
    if (distSq >= r * r) return 0;
    var dist = Math.sqrt(distSq);
    var nx = 0, ny = -1, overlap = r;
    if (dist > 0.0001) {
      nx = dx / dist; ny = dy / dist; overlap = r - dist;
    } else {
      var dl = entity.x - rect.x, dr = rect.x + rect.w - entity.x;
      var dt = entity.y - rect.y, db = rect.y + rect.h - entity.y;
      var m = Math.min(dl, dr, dt, db);
      if (m === dl) { nx = -1; ny = 0; overlap = dl + r; }
      else if (m === dr) { nx = 1; ny = 0; overlap = dr + r; }
      else if (m === dt) { nx = 0; ny = -1; overlap = dt + r; }
      else { nx = 0; ny = 1; overlap = db + r; }
    }
    entity.x += nx * overlap;
    entity.y += ny * overlap;
    var vn = (entity.vx || 0) * nx + (entity.vy || 0) * ny;
    if (vn < 0) {
      var b = typeof bounce === 'number' ? bounce : 0.25;
      entity.vx = (entity.vx || 0) - (1 + b) * vn * nx;
      entity.vy = (entity.vy || 0) - (1 + b) * vn * ny;
      return Math.abs(vn);
    }
    return 0;
  }
  function raycastRects(x0, y0, dx, dy, maxDist, rects) {
    var steps = Math.max(8, Math.ceil(maxDist / 16));
    var step = maxDist / steps;
    for (var s = 1; s <= steps; s++) {
      var px = x0 + dx * step * s;
      var py = y0 + dy * step * s;
      for (var i = 0; i < rects.length; i++) {
        var r = rects[i];
        if (px >= r.x && px <= r.x + r.w && py >= r.y && py <= r.y + r.h) {
          return { hit: true, x: px, y: py, dist: step * s, rect: r };
        }
      }
    }
    return { hit: false, x: x0 + dx * maxDist, y: y0 + dy * maxDist, dist: maxDist, rect: null };
  }

  // ---- @aio/world ----
  function createSeededRng(seed) {
    var s = (seed || 1337) >>> 0;
    return function() {
      s = (s + 0x6D2B79F5) >>> 0;
      var t = Math.imul(s ^ (s >>> 15), 1 | s);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
  }
  function createCityMap(opts) {
    var o = opts || {};
    var cols = o.cols || 7;
    var rows = o.rows || 7;
    var blockSize = o.blockSize || 340;
    var roadW = o.roadWidth || 128;
    var cell = blockSize + roadW;
    var width = cols * cell + roadW;
    var height = rows * cell + roadW;
    var rng = createSeededRng(o.seed || 2049);
    var buildings = [];
    var parks = [];
    var waters = [];
    var lamps = [];
    var palettes = [
      ['#262F3F', '#334155', '#38BDF8'],
      ['#2B2738', '#3F3A56', '#A78BFA'],
      ['#2E2B29', '#44403C', '#F59E0B'],
      ['#1F2E36', '#2C424E', '#34D399'],
      ['#33282E', '#4C3B45', '#FB7185']
    ];
    for (var r = 0; r < rows; r++) {
      for (var c = 0; c < cols; c++) {
        var bx = roadW + c * cell;
        var by = roadW + r * cell;
        lamps.push({ x: bx - 10, y: by - 10 }, { x: bx + blockSize + 10, y: by - 10 });
        lamps.push({ x: bx - 10, y: by + blockSize + 10 }, { x: bx + blockSize + 10, y: by + blockSize + 10 });
        if (c === cols - 1 && r >= 1 && r <= rows - 2) {
          waters.push({ x: bx + 20, y: by + 20, w: blockSize - 40, h: blockSize - 40, color: '#0C4A6E' });
          continue;
        }
        if ((c === Math.floor(cols / 2) && r === Math.floor(rows / 2)) || rng() < 0.14) {
          parks.push({ x: bx + 14, y: by + 14, w: blockSize - 28, h: blockSize - 28, color: '#14532D' });
          continue;
        }
        var subCols = rng() > 0.4 ? 2 : 1;
        var subRows = rng() > 0.4 ? 2 : 1;
        var pad = 22;
        var gap = 16;
        var sw = (blockSize - pad * 2 - gap * (subCols - 1)) / subCols;
        var sh = (blockSize - pad * 2 - gap * (subRows - 1)) / subRows;
        for (var sr = 0; sr < subRows; sr++) {
          for (var sc = 0; sc < subCols; sc++) {
            var pal = palettes[Math.floor(rng() * palettes.length)];
            var isDowntown = Math.abs(c - cols * 0.4) < 1.6 && Math.abs(r - rows * 0.45) < 1.6;
            var h = isDowntown ? 0.22 + rng() * 0.28 : 0.10 + rng() * 0.16;
            buildings.push({
              x: bx + pad + sc * (sw + gap),
              y: by + pad + sr * (sh + gap),
              w: sw, h: sh,
              height: h,
              wall: pal[0],
              roof: pal[1],
              accent: pal[2],
              hasHelipad: isDowntown && sw > 110 && sh > 110 && rng() > 0.68,
              hasNeon: rng() > 0.55,
              color: '#475569'
            });
          }
        }
      }
    }
    var grid = createSpatialGrid(220);
    for (var i = 0; i < buildings.length; i++) grid.insertRect(buildings[i]);
    return {
      cols: cols, rows: rows, blockSize: blockSize, roadW: roadW, cell: cell,
      width: width, height: height,
      buildings: buildings, parks: parks, waters: waters, lamps: lamps, grid: grid
    };
  }
  function getRoadWaypoint(city, col, row) {
    var c = clamp(col, 0, city.cols);
    var r = clamp(row, 0, city.rows);
    return { x: c * city.cell + city.roadW * 0.5, y: r * city.cell + city.roadW * 0.5 };
  }
  function drawCity25D(ctx, city, cam, viewW, viewH, elapsed) {
    var halfW = (viewW * 0.65) / cam.zoom;
    var halfH = (viewH * 0.65) / cam.zoom;
    var left = cam.x - halfW;
    var right = cam.x + halfW;
    var top = cam.y - halfH;
    var bottom = cam.y + halfH;

    // Frustum-clamped asphalt base
    var visX0 = Math.max(0, left - 24);
    var visY0 = Math.max(0, top - 24);
    var visX1 = Math.min(city.width, right + 24);
    var visY1 = Math.min(city.height, bottom + 24);
    if (visX1 > visX0 && visY1 > visY0) {
      ctx.fillStyle = '#151922';
      ctx.fillRect(visX0, visY0, visX1 - visX0, visY1 - visY0);
    }

    // Batched, frustum-clamped dashed road lane markings (single stroke)
    var dashStartY = Math.max(0, Math.floor((top - 36) / 36) * 36);
    var dashEndY = Math.min(city.height, bottom + 36);
    var dashStartX = Math.max(0, Math.floor((left - 36) / 36) * 36);
    var dashEndX = Math.min(city.width, right + 36);
    ctx.strokeStyle = 'rgba(250, 204, 21, 0.34)';
    ctx.lineWidth = 2.5;
    ctx.setLineDash([18, 18]);
    ctx.beginPath();
    for (var c = 0; c <= city.cols; c++) {
      var rx = c * city.cell + city.roadW * 0.5;
      if (rx < left - 40 || rx > right + 40) continue;
      ctx.moveTo(rx, dashStartY); ctx.lineTo(rx, dashEndY);
    }
    for (var r = 0; r <= city.rows; r++) {
      var ry = r * city.cell + city.roadW * 0.5;
      if (ry < top - 40 || ry > bottom + 40) continue;
      ctx.moveTo(dashStartX, ry); ctx.lineTo(dashEndX, ry);
    }
    ctx.stroke();
    ctx.setLineDash([]);

    // Sidewalk slabs (hoisted styles)
    ctx.fillStyle = '#252B37';
    ctx.strokeStyle = '#363E4F';
    ctx.lineWidth = 3;
    for (var sr = 0; sr < city.rows; sr++) {
      var by = city.roadW + sr * city.cell;
      if (by + city.blockSize < top || by > bottom) continue;
      for (var sc = 0; sc < city.cols; sc++) {
        var bx = city.roadW + sc * city.cell;
        if (bx + city.blockSize < left || bx > right) continue;
        ctx.fillRect(bx, by, city.blockSize, city.blockSize);
        ctx.strokeRect(bx + 1.5, by + 1.5, city.blockSize - 3, city.blockSize - 3);
      }
    }

    // Parks
    for (var p = 0; p < city.parks.length; p++) {
      var pk = city.parks[p];
      if (pk.x + pk.w < left || pk.x > right || pk.y + pk.h < top || pk.y > bottom) continue;
      ctx.fillStyle = '#14452F';
      ctx.fillRect(pk.x, pk.y, pk.w, pk.h);
      ctx.strokeStyle = 'rgba(226, 232, 240, 0.16)';
      ctx.lineWidth = 10;
      ctx.beginPath();
      ctx.moveTo(pk.x + pk.w * 0.5, pk.y); ctx.lineTo(pk.x + pk.w * 0.5, pk.y + pk.h);
      ctx.moveTo(pk.x, pk.y + pk.h * 0.5); ctx.lineTo(pk.x + pk.w, pk.y + pk.h * 0.5);
      ctx.stroke();
      ctx.fillStyle = '#1E6B47';
      ctx.beginPath();
      for (var t = 0; t < 4; t++) {
        var tx = pk.x + (t % 2 === 0 ? 52 : pk.w - 52);
        var ty = pk.y + (t < 2 ? 52 : pk.h - 52);
        ctx.moveTo(tx + 24, ty);
        ctx.arc(tx, ty, 24, 0, Math.PI * 2);
      }
      ctx.fill();
    }

    // Waterfront (batched waves per tile)
    for (var w = 0; w < city.waters.length; w++) {
      var wt = city.waters[w];
      if (wt.x + wt.w < left || wt.x > right || wt.y + wt.h < top || wt.y > bottom) continue;
      ctx.fillStyle = '#0B3B5B';
      ctx.fillRect(wt.x, wt.y, wt.w, wt.h);
      ctx.strokeStyle = 'rgba(125, 211, 252, 0.18)';
      ctx.lineWidth = 2;
      ctx.beginPath();
      for (var wy = wt.y + 28; wy < wt.y + wt.h - 20; wy += 36) {
        var waveOff = Math.sin((elapsed || 0) * 1.8 + wy * 0.05) * 12;
        ctx.moveTo(wt.x + 24 + waveOff, wy); ctx.lineTo(wt.x + wt.w - 24 + waveOff, wy);
      }
      ctx.stroke();
    }

    // Ground shadows
    ctx.fillStyle = 'rgba(0, 0, 0, 0.34)';
    for (var s = 0; s < city.buildings.length; s++) {
      var sb = city.buildings[s];
      if (sb.x + sb.w < left - 60 || sb.x > right + 60 || sb.y + sb.h < top - 60 || sb.y > bottom + 60) continue;
      ctx.fillRect(sb.x + 14, sb.y + 18, sb.w, sb.h);
    }
  }
  function drawCityRoofs25D(ctx, city, cam, viewW, viewH) {
    var left = cam.x - (viewW * 0.72) / cam.zoom;
    var right = cam.x + (viewW * 0.72) / cam.zoom;
    var top = cam.y - (viewH * 0.72) / cam.zoom;
    var bottom = cam.y + (viewH * 0.72) / cam.zoom;
    for (var i = 0; i < city.buildings.length; i++) {
      var b = city.buildings[i];
      if (b.x + b.w < left || b.x > right || b.y + b.h < top || b.y > bottom) continue;
      var cx = b.x + b.w * 0.5;
      var cy = b.y + b.h * 0.5;
      var ox = clamp((cx - cam.x) * b.height, -70, 70);
      var oy = clamp((cy - cam.y) * b.height, -70, 70);
      var rx = b.x + ox, ry = b.y + oy;

      // Back-face culled perspective walls (at most 2 visible faces per building)
      if (oy > 0.25 || oy < -0.25) {
        ctx.fillStyle = b.wall;
        ctx.beginPath();
        if (oy > 0.25) {
          ctx.moveTo(b.x, b.y); ctx.lineTo(rx, ry); ctx.lineTo(rx + b.w, ry); ctx.lineTo(b.x + b.w, b.y);
        } else {
          ctx.moveTo(b.x, b.y + b.h); ctx.lineTo(rx, ry + b.h); ctx.lineTo(rx + b.w, ry + b.h); ctx.lineTo(b.x + b.w, b.y + b.h);
        }
        ctx.closePath();
        ctx.fill();
      }
      if (ox > 0.25 || ox < -0.25) {
        ctx.fillStyle = b.wall;
        ctx.beginPath();
        if (ox > 0.25) {
          ctx.moveTo(b.x, b.y); ctx.lineTo(rx, ry); ctx.lineTo(rx, ry + b.h); ctx.lineTo(b.x, b.y + b.h);
        } else {
          ctx.moveTo(b.x + b.w, b.y); ctx.lineTo(rx + b.w, ry); ctx.lineTo(rx + b.w, ry + b.h); ctx.lineTo(b.x + b.w, b.y + b.h);
        }
        ctx.closePath();
        ctx.fill();
        ctx.fillStyle = 'rgba(0, 0, 0, 0.16)';
        ctx.fill();
      }

      // Extruded roof
      ctx.fillStyle = b.roof;
      ctx.fillRect(rx, ry, b.w, b.h);
      ctx.strokeStyle = b.hasNeon ? b.accent : 'rgba(255,255,255,0.12)';
      ctx.lineWidth = b.hasNeon ? 2 : 1;
      ctx.strokeRect(rx + 1, ry + 1, b.w - 2, b.h - 2);

      // Rooftop mechanical unit or helipad
      if (b.hasHelipad) {
        ctx.strokeStyle = 'rgba(250, 204, 21, 0.72)';
        ctx.lineWidth = 2;
        ctx.beginPath(); ctx.arc(rx + b.w * 0.5, ry + b.h * 0.5, Math.min(b.w, b.h) * 0.28, 0, Math.PI * 2); ctx.stroke();
        ctx.fillStyle = 'rgba(250, 204, 21, 0.8)';
        ctx.font = '700 18px sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillText('H', rx + b.w * 0.5, ry + b.h * 0.5 + 1);
      } else {
        ctx.fillStyle = 'rgba(15, 23, 42, 0.36)';
        ctx.fillRect(rx + 14, ry + 14, Math.min(28, b.w * 0.3), Math.min(18, b.h * 0.24));
      }
    }
  }
  drawCity25D.drawRoofs = drawCityRoofs25D;

  // ---- @aio/audio ----
  function createAudio() {
    var ctx = null;
    var muted = false;
    var engOsc = null;
    var engGain = null;
    function unlock() {
      try {
        if (!ctx) {
          var AC = window.AudioContext || window.webkitAudioContext;
          if (!AC) return null;
          ctx = new AC();
        }
        if (ctx.state === 'suspended') ctx.resume();
      } catch (_) {}
      return ctx;
    }
    window.addEventListener('pointerdown', unlock, { passive: true });
    window.addEventListener('touchstart', unlock, { passive: true });
    window.addEventListener('keydown', unlock, { passive: true });
    window.__aioAudioUnlock = unlock;
    return {
      unlock: unlock,
      get muted() { return muted; },
      setMuted: function(m) {
        muted = !!m;
        if (engGain && ctx) engGain.gain.setTargetAtTime(muted ? 0 : 0.02, ctx.currentTime, 0.05);
      },
      _getCtx: function() { return muted ? null : (ctx && ctx.state === 'running' ? ctx : null); },
      _engine: function(rpmNorm, active) {
        var ac = muted ? null : (ctx && ctx.state === 'running' ? ctx : null);
        if (!ac) return;
        if (!engOsc) {
          engOsc = ac.createOscillator();
          engGain = ac.createGain();
          engOsc.type = 'sawtooth';
          var filter = ac.createBiquadFilter();
          filter.type = 'lowpass';
          filter.frequency.value = 260;
          engOsc.connect(filter);
          filter.connect(engGain);
          engGain.connect(ac.destination);
          engGain.gain.value = 0;
          engOsc.start();
        }
        var targetGain = active ? (0.018 + clamp(rpmNorm, 0, 1) * 0.032) : 0;
        var targetFreq = 46 + clamp(rpmNorm, 0, 1.4) * 118;
        engGain.gain.setTargetAtTime(targetGain, ac.currentTime, 0.06);
        engOsc.frequency.setTargetAtTime(targetFreq, ac.currentTime, 0.06);
      }
    };
  }
  function setMuted(audio, m) { if (audio && audio.setMuted) audio.setMuted(m); }
  function setEngineRpm(audio, rpmNorm, active) { if (audio && audio._engine) audio._engine(rpmNorm, active); }
  function playSfx(audio, kind) {
    if (!audio || !audio._getCtx) return;
    var ac = audio._getCtx();
    if (!ac) return;
    var now = ac.currentTime;
    try {
      var osc = ac.createOscillator();
      var g = ac.createGain();
      osc.connect(g); g.connect(ac.destination);
      if (kind === 'horn') {
        osc.type = 'sawtooth'; osc.frequency.setValueAtTime(340, now);
        g.gain.setValueAtTime(0.06, now); g.gain.exponentialRampToValueAtTime(0.001, now + 0.24);
        osc.start(now); osc.stop(now + 0.25);
      } else if (kind === 'siren') {
        osc.type = 'triangle'; osc.frequency.setValueAtTime(580, now);
        osc.frequency.linearRampToValueAtTime(860, now + 0.25);
        g.gain.setValueAtTime(0.032, now); g.gain.exponentialRampToValueAtTime(0.001, now + 0.28);
        osc.start(now); osc.stop(now + 0.30);
      } else if (kind === 'crash' || kind === 'explosion') {
        osc.type = 'square'; osc.frequency.setValueAtTime(kind === 'explosion' ? 110 : 150, now);
        osc.frequency.exponentialRampToValueAtTime(28, now + (kind === 'explosion' ? 0.34 : 0.16));
        g.gain.setValueAtTime(kind === 'explosion' ? 0.09 : 0.06, now);
        g.gain.exponentialRampToValueAtTime(0.001, now + (kind === 'explosion' ? 0.36 : 0.18));
        osc.start(now); osc.stop(now + (kind === 'explosion' ? 0.38 : 0.2));
      } else if (kind === 'cash' || kind === 'pickup' || kind === 'mission') {
        osc.type = 'sine';
        osc.frequency.setValueAtTime(523, now);
        osc.frequency.setValueAtTime(659, now + 0.07);
        if (kind === 'mission') osc.frequency.setValueAtTime(784, now + 0.14);
        g.gain.setValueAtTime(0.07, now);
        g.gain.exponentialRampToValueAtTime(0.001, now + (kind === 'mission' ? 0.36 : 0.2));
        osc.start(now); osc.stop(now + (kind === 'mission' ? 0.38 : 0.22));
      } else {
        osc.type = 'triangle';
        osc.frequency.setValueAtTime(kind === 'door' ? 210 : 420, now);
        osc.frequency.exponentialRampToValueAtTime(kind === 'door' ? 120 : 280, now + 0.08);
        g.gain.setValueAtTime(0.045, now); g.gain.exponentialRampToValueAtTime(0.001, now + 0.09);
        osc.start(now); osc.stop(now + 0.1);
      }
    } catch (_) {}
  }

  // ---- @aio/fx ----
  function createParticles(maxCount) {
    return { max: Math.min(1024, maxCount || 256), list: [] };
  }
  function emitBurst(pool, x, y, count, opts) {
    var o = opts || {};
    var n = Math.min(count || 8, 48);
    for (var i = 0; i < n; i++) {
      if (pool.list.length >= pool.max) pool.list.shift();
      var ang = Math.random() * Math.PI * 2;
      var spd = (o.minSpeed || 20) + Math.random() * ((o.maxSpeed || 120) - (o.minSpeed || 20));
      pool.list.push({
        x: x, y: y,
        vx: Math.cos(ang) * spd, vy: Math.sin(ang) * spd,
        life: o.life || 0.45, maxLife: o.life || 0.45,
        r: o.r || 3.5, color: o.color || '#FACC15'
      });
    }
  }
  function stepParticles(pool, dt) {
    var safeDt = clamp(dt || 0.016, 0.001, 0.05);
    for (var i = pool.list.length - 1; i >= 0; i--) {
      var p = pool.list[i];
      p.life -= safeDt;
      if (p.life <= 0) { pool.list.splice(i, 1); continue; }
      p.x += p.vx * safeDt;
      p.y += p.vy * safeDt;
      p.vx *= 0.94; p.vy *= 0.94;
    }
  }
  function drawParticles(ctx, pool) {
    for (var i = 0; i < pool.list.length; i++) {
      var p = pool.list[i];
      ctx.globalAlpha = clamp(p.life / p.maxLife, 0, 1);
      ctx.fillStyle = p.color;
      ctx.beginPath(); ctx.arc(p.x, p.y, p.r, 0, Math.PI * 2); ctx.fill();
    }
    ctx.globalAlpha = 1;
  }
  function createScreenShake() {
    return {
      mag: 0, x: 0, y: 0,
      step: function(dt) {
        this.mag = Math.max(0, this.mag - 36 * clamp(dt || 0.016, 0.001, 0.05));
        this.x = (Math.random() - 0.5) * 2 * this.mag;
        this.y = (Math.random() - 0.5) * 2 * this.mag;
      }
    };
  }
  function triggerShake(shake, amount) {
    if (shake) shake.mag = Math.min(22, Math.max(shake.mag, amount || 6));
  }
  function drawDayNightOverlay(ctx, viewW, viewH, timeOfDay) {
    // timeOfDay: 0..24
    var t = ((timeOfDay % 24) + 24) % 24;
    var darkness = 0;
    var tint = 'rgba(8, 12, 28, ';
    if (t < 5.5) darkness = 0.42;
    else if (t < 7.5) darkness = lerp(0.42, 0.0, (t - 5.5) / 2);
    else if (t < 17.5) darkness = 0.0;
    else if (t < 19.5) { tint = 'rgba(120, 42, 18, '; darkness = lerp(0.0, 0.22, (t - 17.5) / 2); }
    else if (t < 21.0) darkness = lerp(0.18, 0.42, (t - 19.5) / 1.5);
    else darkness = 0.42;
    if (darkness > 0.01) {
      ctx.save();
      ctx.fillStyle = tint + darkness.toFixed(3) + ')';
      ctx.fillRect(0, 0, viewW, viewH);
      ctx.restore();
    }
    return darkness;
  }

  // ---- @aio/net ----
  function createRoom(roomId) {
    var listeners = [];
    var chan = typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel('aio_ark_' + (roomId || 'local')) : null;
    if (chan) {
      chan.onmessage = function(ev) {
        for (var i = 0; i < listeners.length; i++) listeners[i](ev.data);
      };
    }
    return {
      roomId: roomId || 'local',
      isOfflineFallback: !chan,
      send: function(type, payload) {
        var msg = { type: type, payload: payload, ts: Date.now() };
        if (chan) chan.postMessage(msg);
        else for (var i = 0; i < listeners.length; i++) listeners[i](msg);
      },
      onMessage: function(cb) {
        if (typeof cb === 'function') listeners.push(cb);
      },
      close: function() { if (chan) chan.close(); }
    };
  }

  window.__aioModules = {
    '@aio/motion': { spring: spring, stepSpring: stepSpring, easeOutExpo: easeOutExpo, easeInOutCubic: easeInOutCubic, clamp: clamp, lerp: lerp, stagger: stagger },
    '@aio/svg': { svgEl: svgEl, pathBuilder: pathBuilder, glowFilter: glowFilter, ringPath: ringPath },
    '@aio/game': {
      createStage: createStage, createInput: createInput, createCamera: createCamera, loop: loop,
      aabb: aabb, circleHit: circleHit, drawHud: drawHud, drawMinimap: drawMinimap,
      createStateMachine: createStateMachine, saveSlot: saveSlot, loadSlot: loadSlot, listSlots: listSlots
    },
    '@aio/physics': {
      createWorld: createWorld, addBody: addBody, stepWorld: stepWorld, applyImpulse: applyImpulse,
      createSpatialGrid: createSpatialGrid, createVehicle: createVehicle, stepVehicle: stepVehicle,
      resolveCircleRect: resolveCircleRect, raycastRects: raycastRects
    },
    '@aio/world': {
      createSeededRng: createSeededRng, createCityMap: createCityMap, drawCity25D: drawCity25D, getRoadWaypoint: getRoadWaypoint
    },
    '@aio/audio': {
      createAudio: createAudio, playSfx: playSfx, setEngineRpm: setEngineRpm, setMuted: setMuted
    },
    '@aio/fx': {
      createParticles: createParticles, emitBurst: emitBurst, stepParticles: stepParticles, drawParticles: drawParticles,
      createScreenShake: createScreenShake, triggerShake: triggerShake, drawDayNightOverlay: drawDayNightOverlay
    },
    '@aio/net': { createRoom: createRoom }
  };
  window.__aioSdk = window.__aioModules;
})();
    """

    const val ARK_TS_PROMPT_CONTRACTS: String = """
Build publishable, responsive, 60 FPS TypeScript or HTML5/WebGL games.
- For large multi-file games (e.g. GTA-style open-world, RPG, racing, platformer), output modular files using fenced blocks:
  ```file:src/config.ts
  export const WORLD_SEED = 2049;
  ```
  ```file:src/world.ts
  import { createCityMap } from '@aio/world';
  ...
  ```
  ```file:src/main.ts
  import { WORLD_SEED } from './config';
  ...
  ```
- For single-file prototypes, use ```ts or ```html or ```aio-ark {"kind":"game|open_world|story|app|motion","lang":"ts|html","title":"...","code":"..."}.

Bundled Offline @aio/* SDK Packages (do NOT invent external npm packages):
- @aio/game: createStage(canvasId?, {fullscreen?:boolean, width?, height?, maxDpr?}); createInput(canvas) -> {left,right,up,down,action,sprint,interact,brake,map,pause,horn,stickX,stickY,pointerX,pointerY,active,consumePress(name)}; createCamera(x,y,zoom); loop((dt,elapsed,fps)=>void, {fixedStep?}); aabb(a,b); circleHit(a,b); drawHud(ctx,left,right); drawMinimap(ctx,{x,y,size,scale,centerX,centerY,playerAngle,rects,blips,circular}); createStateMachine(initial,states); saveSlot(gameId,slot,data); loadSlot(gameId,slot,fallback); listSlots(gameId)
- @aio/physics: createWorld(gravityY?, maxBodies<=4096); addBody(world, body); stepWorld(world, dt, bounds); applyImpulse(body, ix, iy); createSpatialGrid(cellSize); createVehicle(opts); stepVehicle(vehicle, {throttle,steer,handbrake,boost}, dt); resolveCircleRect(entity, rect, bounce?); raycastRects(x0,y0,dx,dy,maxDist,rects)
- @aio/world: createSeededRng(seed); createCityMap({cols,rows,blockSize,roadWidth,seed}); drawCity25D(ctx,city,cam,w,h,elapsed) (+ drawCity25D.drawRoofs); getRoadWaypoint(city,col,row)
- @aio/audio: createAudio(); playSfx(audio, 'horn'|'siren'|'crash'|'explosion'|'cash'|'pickup'|'mission'|'door'|'click'); setEngineRpm(audio, rpmNorm, active); setMuted(audio, muted)
- @aio/fx: createParticles(max); emitBurst(pool,x,y,count,{minSpeed,maxSpeed,life,r,color}); stepParticles(pool,dt); drawParticles(ctx,pool); createScreenShake(); triggerShake(shake,amount); drawDayNightOverlay(ctx,w,h,timeOfDay0to24)
- @aio/motion: spring(stiffness,damping,initial); stepSpring(state,target,dt); easeOutExpo(t); easeInOutCubic(t); clamp(v,min,max); lerp(a,b,t); stagger(index,delayMs)
- @aio/svg: svgEl(tag,attrs); pathBuilder(); glowFilter(id,stdDev); ringPath(cx,cy,r,startRad,endRad)
- @aio/net: createRoom(roomId) -> {send(type,payload), onMessage(cb), close()}

Quality & Audit Rules (enforced automatically):
- Prefer `createStage('gameCanvas', { fullscreen: true })` for immersive publishable games.
- Support both keyboard (WASD/Arrows, E interact, Space brake/action, Shift sprint/nitro, M map) AND virtual analog stick (`input.stickX`, `input.stickY`).
- Zero `as any`, `: any`, `@ts-ignore`, `@ts-nocheck`, `eval`, `new Function`, unguarded `while (true)`, or empty `catch {}`.
- Persist progress with `saveSlot`/`loadSlot`. Use Web Audio via `@aio/audio` (never external CDN audio URLs).
    """

    val DEFAULT_TS_ARCADE_SOURCE: String = """
import { createStage, createInput, loop, circleHit, drawHud } from '@aio/game';
import { createWorld, addBody, stepWorld } from '@aio/physics';
import { spring, stepSpring, clamp } from '@aio/motion';

interface EnergyNode {
  x: number;
  y: number;
  r: number;
  alive: boolean;
  hue: string;
}

const stage = createStage('gameCanvas', { fullscreen: true, maxDpr: 1.5 });
const ctx = stage.ctx;
const input = createInput(stage.canvas);
const world = createWorld(0, 128);
const paddleSpring = spring(360, 26, stage.width * 0.5);

let lastW: number = stage.width;
let lastH: number = stage.height;
let targetX: number = stage.width * 0.5;
let score: number = 0;
let wave: number = 1;

const ball = addBody(world, { x: stage.width * 0.5, y: stage.height * 0.6, vx: 165, vy: -205, r: 8, restitution: 1.0 });
const targets: EnergyNode[] = [];

function spawnWave(preserveAlive: boolean = false): void {
  const prevAlive: boolean[] = preserveAlive ? targets.map((t) => t.alive) : [];
  targets.length = 0;
  const palette: string[] = ['#9EC5FF', '#5B9BFF', '#38BDF8'];
  const cols: number = Math.max(5, Math.min(8, Math.floor(stage.width / 64)));
  const rows: number = 3;
  const padX: number = Math.max(32, stage.width * 0.11);
  const stepX: number = cols > 1 ? (stage.width - padX * 2) / (cols - 1) : 0;
  const startY: number = Math.max(56, stage.height * 0.14);
  const stepY: number = Math.max(28, Math.min(40, stage.height * 0.075));
  let idx: number = 0;
  for (let row = 0; row < rows; row++) {
    for (let col = 0; col < cols; col++) {
      targets.push({
        x: padX + col * stepX,
        y: startY + row * stepY,
        r: Math.max(9, Math.min(13, stage.width * 0.028)),
        alive: preserveAlive && idx < prevAlive.length ? prevAlive[idx] : true,
        hue: palette[row % palette.length]
      });
      idx++;
    }
  }
}

spawnWave(false);

loop((dt: number, elapsed: number) => {
  const width: number = stage.width;
  const height: number = stage.height;
  if (width !== lastW || height !== lastH) {
    const ratioX: number = lastW > 0 ? targetX / lastW : 0.5;
    lastW = width;
    lastH = height;
    targetX = ratioX * width;
    if (ball) {
      ball.x = clamp(ball.x, ball.r, width - ball.r);
      ball.y = clamp(ball.y, ball.r, height - ball.r);
    }
    spawnWave(true);
  }

  const paddleW: number = clamp(width * 0.24, 72, 128);
  const halfPaddle: number = paddleW * 0.5;
  const paddleY: number = Math.max(120, height - Math.max(38, height * 0.11));

  if (input.left) targetX -= Math.max(280, width * 0.85) * dt;
  if (input.right) targetX += Math.max(280, width * 0.85) * dt;
  if (Math.abs(input.stickX) > 0.1) targetX += input.stickX * Math.max(280, width * 0.85) * dt;
  if (input.pointerX !== null) targetX = input.pointerX;
  targetX = clamp(targetX, halfPaddle + 4, width - halfPaddle - 4);
  const px: number = stepSpring(paddleSpring, targetX, dt);

  stepWorld(world, dt, { width, height });

  if (ball) {
    if (ball.y + ball.r >= paddleY && ball.y - ball.r <= paddleY + 13 &&
        Math.abs(ball.x - px) <= halfPaddle + 4 && ball.vy > 0) {
      const offset: number = (ball.x - px) / halfPaddle;
      ball.vx = offset * (230 + wave * 14);
      ball.vy = -clamp(Math.abs(ball.vy) * 1.03, 185, 360);
    }

    let remaining: number = 0;
    for (const node of targets) {
      if (!node.alive) continue;
      remaining++;
      if (circleHit(ball, node)) {
        node.alive = false;
        ball.vy *= -1;
        score += 25;
        remaining--;
      }
    }

    if (remaining === 0) {
      wave++;
      ball.x = px;
      ball.y = height * 0.56;
      ball.vy = -Math.abs(ball.vy);
      spawnWave(false);
    }
  }

  ctx.fillStyle = '#0B0E16';
  ctx.fillRect(0, 0, width, height);

  // Single batched grid draw call
  ctx.strokeStyle = 'rgba(91, 155, 255, 0.08)';
  ctx.lineWidth = 1;
  ctx.beginPath();
  for (let gx = 34; gx < width; gx += 34) {
    ctx.moveTo(gx, 0); ctx.lineTo(gx, height);
  }
  for (let gy = 38; gy < height; gy += 38) {
    ctx.moveTo(0, gy); ctx.lineTo(width, gy);
  }
  ctx.stroke();

  for (const node of targets) {
    if (!node.alive) continue;
    ctx.fillStyle = node.hue;
    ctx.beginPath();
    ctx.arc(node.x, node.y, node.r + Math.sin(elapsed * 4 + node.x) * 1.1, 0, Math.PI * 2);
    ctx.fill();
  }

  ctx.fillStyle = '#5B9BFF';
  ctx.beginPath();
  if (ctx.roundRect) ctx.roundRect(px - halfPaddle, paddleY, paddleW, 12, 6);
  else ctx.rect(px - halfPaddle, paddleY, paddleW, 12);
  ctx.fill();

  if (ball) {
    ctx.fillStyle = 'rgba(91, 155, 255, 0.22)';
    ctx.beginPath();
    ctx.arc(ball.x, ball.y, 22, 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = 'rgba(147, 197, 253, 0.50)';
    ctx.beginPath();
    ctx.arc(ball.x, ball.y, 13, 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = '#FFFFFF';
    ctx.beginPath();
    ctx.arc(ball.x, ball.y, ball.r * 0.78, 0, Math.PI * 2);
    ctx.fill();
  }

  drawHud(ctx, 'SCORE ' + score, 'WAVE ' + wave + ' · TS ARK');
});
    """.trimIndent()
}
