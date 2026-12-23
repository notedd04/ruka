package com.example.engine

/**
 * AIO Kit: a small offline runtime for creations. Storage, dialogs, sound, haptics, motion, charts,
 * routing, gestures and a safe DOM builder, all behind one `aio` global. Generated from `kit/` JS files
 * (see docs/aio_kit); edit the JS sources, run the test, regenerate. Never loads anything remote.
 */
object AioKit {
    val CORE: String = """(function (g) {
  'use strict';
  var aio = g.aio = g.aio || {};
  aio.version = '1.0';
  aio.${'$'} = function (sel, root) { return (root || document).querySelector(sel); };
  aio.${'$'}${'$'} = function (sel, root) { return Array.prototype.slice.call((root || document).querySelectorAll(sel)); };
  aio.clamp = function (v, a, b) { return Math.max(a, Math.min(b, v)); };
  aio.lerp = function (a, b, t) { return a + (b - a) * t; };
  aio.rand = function (a, b) { if (b === undefined) { b = a; a = 0; } return a + Math.random() * (b - a); };
  aio.randInt = function (a, b) { return Math.floor(aio.rand(a, b + 1)); };
  aio.pick = function (arr) { return arr[Math.floor(Math.random() * arr.length)]; };
  aio.shuffle = function (arr) { var a = arr.slice(), i, j, t; for (i = a.length - 1; i > 0; i--) { j = Math.floor(Math.random() * (i + 1)); t = a[i]; a[i] = a[j]; a[j] = t; } return a; };
  aio.uid = function () { return Math.random().toString(36).slice(2, 10); };
  aio.reduceMotion = function () { try { return g.matchMedia('(prefers-reduced-motion: reduce)').matches; } catch (e) { return false; } };
  aio.ready = function (fn) { if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', fn); else fn(); };
  aio.on = function (el, type, fn, opts) { el.addEventListener(type, fn, opts); return function () { el.removeEventListener(type, fn, opts); }; };
  aio.esc = function (s) { return String(s).replace(/[&<>"']/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]; }); };
  aio.fmt = {
    number: function (n) { return Math.abs(n) >= 1e6 ? (n / 1e6).toFixed(1) + 'M' : Math.abs(n) >= 1e3 ? (n / 1e3).toFixed(1) + 'k' : String(Math.round(n * 100) / 100); },
    money: function (n, cur) { return (cur || '${'$'}') + aio.fmt.number(n); },
    percent: function (n, d) { return (n * 100).toFixed(d === undefined ? 0 : d) + '%'; },
    time: function (sec) { sec = Math.max(0, Math.floor(sec)); var m = Math.floor(sec / 60), s = sec % 60; return m + ':' + (s < 10 ? '0' : '') + s; }
  };
  function toHsl(hex) {
    var m = /^#?([0-9a-f]{3}|[0-9a-f]{6})${'$'}/i.exec(String(hex).trim()); if (!m) return null; var h = m[1]; if (h.length === 3) h = h.replace(/(.)/g, '${'$'}1${'$'}1');
    var r = parseInt(h.slice(0, 2), 16) / 255, g = parseInt(h.slice(2, 4), 16) / 255, b = parseInt(h.slice(4, 6), 16) / 255, mx = Math.max(r, g, b), mn = Math.min(r, g, b), l = (mx + mn) / 2, s = 0, hh = 0, d = mx - mn;
    if (d) { s = l > .5 ? d / (2 - mx - mn) : d / (mx + mn); hh = mx === r ? (g - b) / d + (g < b ? 6 : 0) : mx === g ? (b - r) / d + 2 : (r - g) / d + 4; hh *= 60; }
    return { h: hh, s: s, l: l };
  }
  function fromHsl(h, s, l) {
    h = ((h % 360) + 360) % 360; var c = (1 - Math.abs(2 * l - 1)) * s, x = c * (1 - Math.abs((h / 60) % 2 - 1)), m = l - c / 2, r = 0, g = 0, b = 0;
    if (h < 60) { r = c; g = x; } else if (h < 120) { r = x; g = c; } else if (h < 180) { g = c; b = x; } else if (h < 240) { g = x; b = c; } else if (h < 300) { r = x; b = c; } else { r = c; b = x; }
    function p(v) { var n = Math.round((v + m) * 255).toString(16); return n.length < 2 ? '0' + n : n; }
    return '#' + p(r) + p(g) + p(b);
  }
  /** n colours that follow the creation's own palette (--accent, --accent2, then hue steps). Use for charts, tags, categories. */
  aio.palette = function (n) {
    var cs = getComputedStyle(document.documentElement), a = (cs.getPropertyValue('--accent') || cs.getPropertyValue('--cobalt')).trim(), b = (cs.getPropertyValue('--accent2') || cs.getPropertyValue('--ice')).trim();
    var ha = toHsl(a) || toHsl('#3D6BFF'); a = toHsl(a) ? a : '#3D6BFF'; b = toHsl(b) ? b : fromHsl(ha.h + 35, ha.s, Math.min(.8, ha.l + .1));
    var out = [a, b]; for (var i = 2; i < n; i++) out.push(fromHsl(ha.h + i * 47, Math.max(.45, ha.s), ha.l));
    return out.slice(0, n);
  };
  aio._style = function (id, css) { if (document.getElementById(id)) return; var s = document.createElement('style'); s.id = id; s.textContent = css; document.head.appendChild(s); };
})(window);
"""

    private val STORE_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  function clone(v) { return v === undefined ? v : JSON.parse(JSON.stringify(v)); }
  /** Persistent state. aio.store('todos', []) -> {get,set,update,subscribe,reset}. Never throws if storage is blocked. */
  aio.store = function (key, initial) {
    var k = 'aio:' + (document.title || 'app') + ':' + key, state = clone(initial), subs = [], timer = null;
    try { var raw = g.localStorage.getItem(k); if (raw !== null) { var v = JSON.parse(raw); state = (v && typeof v === 'object' && !Array.isArray(v) && initial && typeof initial === 'object' && !Array.isArray(initial)) ? Object.assign({}, clone(initial), v) : v; } } catch (e) { }
    function save() { clearTimeout(timer); timer = setTimeout(function () { try { g.localStorage.setItem(k, JSON.stringify(state)); } catch (e) { } }, 120); }
    function emit() { subs.slice().forEach(function (f) { try { f(state); } catch (e) { console.error(e); } }); }
    var api = {
      get: function () { return state; },
      set: function (next) { state = typeof next === 'function' ? next(state) : next; save(); emit(); return state; },
      update: function (patch) { if (state && typeof state === 'object' && !Array.isArray(state)) state = Object.assign({}, state, typeof patch === 'function' ? patch(state) : patch); else state = typeof patch === 'function' ? patch(state) : patch; save(); emit(); return state; },
      subscribe: function (fn) { subs.push(fn); return function () { subs = subs.filter(function (f) { return f !== fn; }); }; },
      reset: function () { state = clone(initial); try { g.localStorage.removeItem(k); } catch (e) { } emit(); return state; }
    };
    return api;
  };
})(window);
"""

    private val UI_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  aio._style('aio-ui-css',
    '.aio-toast-host{position:fixed;left:0;right:0;bottom:calc(18px + env(safe-area-inset-bottom));display:flex;flex-direction:column;align-items:center;gap:8px;pointer-events:none;z-index:2147483000}' +
    '.aio-toast{max-width:min(92vw,420px);padding:11px 18px;border-radius:999px;background:var(--text,#111);color:var(--bg,#fff);font:500 14px/1.3 var(--font,system-ui,sans-serif);box-shadow:0 10px 30px rgba(0,0,0,.35);opacity:0;transform:translateY(14px) scale(.96);transition:opacity .25s,transform .35s cubic-bezier(.2,.9,.3,1.3)}' +
    '.aio-toast.on{opacity:1;transform:none}.aio-toast.ok{background:var(--ok,#4ade80);color:#06210f}.aio-toast.bad{background:var(--bad,#f87171);color:#2b0707}' +
    '.aio-scrim{position:fixed;inset:0;background:rgba(3,6,14,.58);backdrop-filter:blur(6px);display:flex;align-items:flex-end;justify-content:center;padding:16px;padding-bottom:calc(16px + env(safe-area-inset-bottom));opacity:0;transition:opacity .22s;z-index:2147483001}' +
    '.aio-scrim.on{opacity:1}.aio-dialog{width:min(100%,420px);background:var(--surface,#fff);color:var(--text,#111);border:1px solid var(--line,#ddd);border-radius:22px;padding:20px;transform:translateY(24px) scale(.97);transition:transform .35s cubic-bezier(.2,.9,.3,1.2);font-family:var(--font,system-ui,sans-serif)}' +
    '.aio-scrim.on .aio-dialog{transform:none}.aio-dialog h3{margin:0 0 6px;font:700 1.15rem var(--disp,system-ui,sans-serif)}.aio-dialog .b{color:var(--muted,#667);font-size:.95rem;line-height:1.5;margin-bottom:16px}' +
    '.aio-dialog .a{display:flex;gap:10px;justify-content:flex-end;flex-wrap:wrap}.aio-dialog button{min-height:44px;min-width:44px;padding:0 18px;border-radius:12px;border:1px solid var(--line,#ddd);background:var(--surface2,#eee);color:inherit;font:600 .95rem inherit;cursor:pointer}' +
    '.aio-dialog button.p{background:var(--cobalt,#3d6bff);border-color:transparent;color:#fff}.aio-dialog button.d{background:var(--bad,#f87171);border-color:transparent;color:#2b0707}');
  var host = null;
  /** Non-blocking message. aio.toast('Saved', {tone:'ok'|'bad', ms:2200}) */
  aio.toast = function (msg, o) {
    o = o || {};
    if (!host) { host = document.createElement('div'); host.className = 'aio-toast-host'; host.setAttribute('role', 'status'); host.setAttribute('aria-live', 'polite'); document.body.appendChild(host); }
    var t = document.createElement('div'); t.className = 'aio-toast' + (o.tone ? ' ' + o.tone : ''); t.textContent = msg; host.appendChild(t);
    requestAnimationFrame(function () { requestAnimationFrame(function () { t.classList.add('on'); }); });
    setTimeout(function () { t.classList.remove('on'); setTimeout(function () { if (t.parentNode) t.parentNode.removeChild(t); }, 350); }, o.ms || 2200);
  };
  /** Modal. Resolves with the chosen action's value (or null if dismissed). Replaces alert/confirm/prompt. */
  aio.dialog = function (o) {
    o = o || {};
    return new Promise(function (resolve) {
      var prev = document.activeElement, s = document.createElement('div'); s.className = 'aio-scrim';
      var d = document.createElement('div'); d.className = 'aio-dialog'; d.setAttribute('role', 'dialog'); d.setAttribute('aria-modal', 'true');
      var acts = o.actions && o.actions.length ? o.actions : [{ label: 'OK', value: true, primary: true }];
      d.innerHTML = (o.title ? '<h3>' + aio.esc(o.title) + '</h3>' : '') + '<div class="b">' + (o.html || aio.esc(o.body || '')) + '</div>' + (o.input ? '<input class="aio-in" style="width:100%;min-height:46px;margin-bottom:14px;padding:0 14px;border-radius:12px;border:1px solid var(--line,#ddd);background:var(--bg,#fff);color:inherit;font:inherit" value="' + aio.esc(o.value || '') + '" aria-label="' + aio.esc(o.title || 'Input') + '">' : '') + '<div class="a"></div>';
      var row = d.querySelector('.a'), inp = d.querySelector('.aio-in');
      function close(v) { s.classList.remove('on'); setTimeout(function () { if (s.parentNode) s.parentNode.removeChild(s); try { if (prev && prev.focus) prev.focus(); } catch (e) { } resolve(v); }, 220); document.removeEventListener('keydown', key, true); }
      acts.forEach(function (a) { var b = document.createElement('button'); b.type = 'button'; b.textContent = a.label; if (a.primary) b.className = 'p'; if (a.danger) b.className = 'd'; b.onclick = function () { close(o.input && a.primary ? inp.value : a.value); }; row.appendChild(b); });
      function key(e) { if (e.key === 'Escape') { e.preventDefault(); close(null); } else if (e.key === 'Enter' && inp && document.activeElement === inp) { e.preventDefault(); close(inp.value); } else if (e.key === 'Tab') { var f = d.querySelectorAll('button,input'); if (!f.length) return; var first = f[0], last = f[f.length - 1]; if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus(); } else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus(); } } }
      document.addEventListener('keydown', key, true);
      s.addEventListener('click', function (e) { if (e.target === s) close(null); });
      s.appendChild(d); document.body.appendChild(s);
      requestAnimationFrame(function () { s.classList.add('on'); (inp || row.lastChild).focus(); });
    });
  };
  /** aio.confirm('Delete this?') -> Promise<boolean> */
  aio.confirm = function (body, o) { o = o || {}; return aio.dialog({ title: o.title || 'Are you sure?', body: body, actions: [{ label: o.cancel || 'Cancel', value: false }, { label: o.ok || 'OK', value: true, primary: !o.danger, danger: !!o.danger }] }).then(function (v) { return v === true; }); };
  /** aio.prompt('Name?', 'default') -> Promise<string|null> */
  aio.prompt = function (title, value) { return aio.dialog({ title: title, input: true, value: value || '', actions: [{ label: 'Cancel', value: null }, { label: 'OK', value: true, primary: true }] }).then(function (v) { return v === null || v === true ? null : v; }); };
})(window);
"""

    private val SFX_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio, ctx = null, muted = false, MUTE_KEY = 'aio:sfx:muted';
  try { muted = g.localStorage.getItem(MUTE_KEY) === '1'; } catch (e) { }
  function ac() { if (!ctx) { var C = g.AudioContext || g.webkitAudioContext; if (!C) return null; try { ctx = new C(); } catch (e) { return null; } } if (ctx.state === 'suspended') ctx.resume(); return ctx; }
  function tone(freq, t0, dur, type, vol, slideTo) {
    var c = ac(); if (!c) return; var o = c.createOscillator(), gn = c.createGain(), t = c.currentTime + t0;
    o.type = type || 'sine'; o.frequency.setValueAtTime(Math.max(20, freq || 220), t); if (slideTo !== null && slideTo !== undefined) o.frequency.exponentialRampToValueAtTime(Math.max(20, slideTo), t + dur);
    gn.gain.setValueAtTime(0.0001, t); gn.gain.exponentialRampToValueAtTime(Math.max(0.0002, vol || 0.2), t + 0.012); gn.gain.exponentialRampToValueAtTime(0.0001, t + dur);
    o.connect(gn); gn.connect(c.destination); o.start(t); o.stop(t + dur + 0.02);
  }
  var LIB = {
    click: function () { tone(520, 0, .06, 'triangle', .14); },
    pop: function () { tone(300, 0, .12, 'sine', .22, 700); },
    success: function () { tone(523, 0, .12, 'triangle', .18); tone(659, .1, .12, 'triangle', .18); tone(784, .2, .22, 'triangle', .2); },
    error: function () { tone(220, 0, .16, 'sawtooth', .14, 140); tone(180, .14, .22, 'sawtooth', .14, 110); },
    coin: function () { tone(988, 0, .07, 'square', .1); tone(1319, .07, .22, 'square', .1); },
    whoosh: function () { tone(900, 0, .25, 'sawtooth', .05, 120); },
    level: function () { [392, 523, 659, 784, 1047].forEach(function (f, i) { tone(f, i * .08, .16, 'triangle', .16); }); },
    hit: function () { tone(160, 0, .14, 'square', .2, 60); }
  };
  /** aio.sfx.fx({freq,slide,dur,wave,vol,pitchVar,combo}) -> parametric offline game SFX (zero harsh repeats). */
  function fx(o) {
    if (muted) return; o = o || {}; var c = ac(); if (!c) return;
    var comboBoost = o.combo ? Math.pow(1.06, Math.min(12, o.combo)) : 1;
    var jitter = o.pitchVar ? (1 + (Math.random() * 2 - 1) * o.pitchVar) : 1;
    var f0 = Math.max(40, (o.freq || 320) * comboBoost * jitter);
    var dur = Math.max(0.03, Math.min(2.5, o.dur || 0.16));
    var t = c.currentTime + (o.delay || 0);
    if (o.noise) {
      var len = Math.floor(c.sampleRate * dur), buf = c.createBuffer(1, len, c.sampleRate), d = buf.getChannelData(0);
      for (var i = 0; i < len; i++) d[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / len, o.decay || 1.6);
      var src = c.createBufferSource(), flt = c.createBiquadFilter(), gN = c.createGain();
      src.buffer = buf; flt.type = o.filter || 'lowpass'; flt.frequency.setValueAtTime(f0, t);
      if (o.slide) flt.frequency.exponentialRampToValueAtTime(Math.max(40, o.slide), t + dur);
      gN.gain.setValueAtTime(Math.max(0.001, o.vol || 0.22), t); gN.gain.exponentialRampToValueAtTime(0.0001, t + dur);
      src.connect(flt); flt.connect(gN); gN.connect(c.destination); src.start(t); src.stop(t + dur + 0.02);
    } else {
      tone(f0, o.delay || 0, dur, o.wave || 'triangle', o.vol || 0.2, o.slide ? Math.max(40, o.slide * comboBoost) : null);
    }
  }
  /** aio.sfx.play('pop'). Names: click pop success error coin whoosh level hit. Works offline (synthesised). */
  aio.sfx = {
    play: function (name) { if (muted) return; var f = LIB[name]; if (f) { try { f(); } catch (e) { } } },
    fx: function (opts) { try { fx(opts); } catch (e) { } },
    note: function (freq, dur, type, vol) { if (!muted) tone(freq, 0, dur || .3, type || 'sine', vol || .2); },
    mute: function (v) { muted = !!v; try { g.localStorage.setItem(MUTE_KEY, muted ? '1' : '0'); } catch (e) { } return muted; },
    isMuted: function () { return muted; },
    names: Object.keys(LIB)
  };
  ['pointerdown', 'keydown'].forEach(function (ev) { document.addEventListener(ev, function once() { ac(); document.removeEventListener(ev, once, true); }, true); });
  aio.haptic = function (kind) { try { if (!navigator.vibrate) return; navigator.vibrate({ light: 10, medium: 20, heavy: 40, success: [12, 40, 12], error: [40, 50, 40], select: 6 }[kind || 'light'] || 10); } catch (e) { } };
})(window);
"""

    private val MOTION_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  aio.ease = {
    linear: function (t) { return t; },
    outCubic: function (t) { return 1 - Math.pow(1 - t, 3); },
    inOutCubic: function (t) { return t < .5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2; },
    outBack: function (t) { var c1 = 1.70158, c3 = c1 + 1; return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2); },
    outElastic: function (t) { return t === 0 || t === 1 ? t : Math.pow(2, -10 * t) * Math.sin((t * 10 - .75) * (2 * Math.PI / 3)) + 1; }
  };
  /** aio.tween({from:0,to:1,ms:600,ease:'outCubic',onUpdate:fn(v),onDone:fn}) -> {cancel} */
  aio.tween = function (o) {
    var ease = typeof o.ease === 'function' ? o.ease : (aio.ease[o.ease] || aio.ease.outCubic), ms = aio.reduceMotion() ? 0 : (o.ms === undefined ? 500 : o.ms), from = o.from === undefined ? 0 : o.from, to = o.to === undefined ? 1 : o.to, t0 = null, id = 0, dead = false;
    function step(t) { if (dead) return; if (t0 === null) t0 = t; var p = ms ? Math.min(1, (t - t0) / ms) : 1; if (o.onUpdate) o.onUpdate(from + (to - from) * ease(p), p); if (p < 1) id = requestAnimationFrame(step); else if (o.onDone) o.onDone(); }
    id = requestAnimationFrame(step);
    return { cancel: function () { dead = true; cancelAnimationFrame(id); } };
  };
  /** aio.countUp(el, 1280, {fmt:aio.fmt.money, ms:800}) */
  aio.countUp = function (el, to, o) { o = o || {}; var f = o.fmt || function (n) { return String(Math.round(n)); }; return aio.tween({ from: o.from || 0, to: to, ms: o.ms || 800, ease: 'outCubic', onUpdate: function (v) { el.textContent = f(v); } }); };
  /** Fade/slide elements in as they scroll into view. aio.reveal('.card') */
  aio.reveal = function (sel, o) {
    o = o || {}; var els = typeof sel === 'string' ? aio.${'$'}${'$'}(sel) : [].concat(sel);
    aio._style('aio-reveal-css', '.aio-rv{opacity:0;transform:translateY(' + (o.dy || 18) + 'px);transition:opacity .6s ease,transform .7s cubic-bezier(.2,.8,.2,1)}.aio-rv.in{opacity:1;transform:none}@media (prefers-reduced-motion:reduce){.aio-rv{opacity:1;transform:none;transition:none}}');
    var io = null; try { io = new IntersectionObserver(function (es) { es.forEach(function (e) { if (e.isIntersecting) { e.target.classList.add('in'); io.unobserve(e.target); } }); }, { threshold: o.threshold || .12 }); } catch (e) { }
    els.forEach(function (el, i) { el.classList.add('aio-rv'); el.style.transitionDelay = (o.stagger === undefined ? 40 : o.stagger) * Math.min(i, 8) + 'ms'; if (io) io.observe(el); else el.classList.add('in'); });
    return els;
  };
  /** Squishy press feedback on buttons. aio.squish('button') */
  aio.squish = function (sel) { aio._style('aio-squish-css', '.aio-sq{transition:transform .18s cubic-bezier(.3,1.6,.5,1)}.aio-sq:active{transform:scale(.93)}'); aio.${'$'}${'$'}(sel || 'button').forEach(function (b) { b.classList.add('aio-sq'); }); };
})(window);
"""

    private val GESTURE_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  /** aio.swipe(el, {left,right,up,down}, {min:48}) -> off(). Ignores mostly-diagonal and slow drags. */
  aio.swipe = function (el, h, o) {
    var min = (o && o.min) || 48, sx = 0, sy = 0, t0 = 0, on = false;
    function down(e) { sx = e.clientX; sy = e.clientY; t0 = Date.now(); on = true; }
    function up(e) { if (!on) return; on = false; var dx = e.clientX - sx, dy = e.clientY - sy, ax = Math.abs(dx), ay = Math.abs(dy); if (Date.now() - t0 > 700 || Math.max(ax, ay) < min) return; if (ax > ay * 1.4) { var f = dx < 0 ? h.left : h.right; if (f) f(e); } else if (ay > ax * 1.4) { var v = dy < 0 ? h.up : h.down; if (v) v(e); } }
    el.addEventListener('pointerdown', down); el.addEventListener('pointerup', up); el.addEventListener('pointercancel', function () { on = false; });
    return function () { el.removeEventListener('pointerdown', down); el.removeEventListener('pointerup', up); };
  };
  /** Long-press. aio.hold(el, fn, 450) */
  aio.hold = function (el, fn, ms) { var t = null; function s(e) { t = setTimeout(function () { fn(e); }, ms || 450); } function c() { clearTimeout(t); } el.addEventListener('pointerdown', s); ['pointerup', 'pointerleave', 'pointercancel'].forEach(function (n) { el.addEventListener(n, c); }); return function () { c(); el.removeEventListener('pointerdown', s); }; };
})(window);
"""

    private val DOM_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  /** Tiny hyperscript. aio.h('button.primary', {onclick:fn}, 'Save') -> element. Text is always escaped. */
  aio.h = function (spec, props) {
    var m = /^([a-z0-9-]*)((?:[.#][\w-]+)*)${'$'}/i.exec(spec) || [null, 'div', ''], el = document.createElement(m[1] || 'div');
    (m[2].match(/[.#][\w-]+/g) || []).forEach(function (p) { if (p[0] === '#') el.id = p.slice(1); else el.classList.add(p.slice(1)); });
    var start = 1;
    if (props && typeof props === 'object' && !(props instanceof Node) && !Array.isArray(props)) { start = 2; Object.keys(props).forEach(function (k) { var v = props[k]; if (k.slice(0, 2) === 'on' && typeof v === 'function') el.addEventListener(k.slice(2), v); else if (k === 'style' && typeof v === 'object') Object.assign(el.style, v); else if (k === 'class') el.className += ' ' + v; else if (v === true) el.setAttribute(k, ''); else if (v !== false && v != null) el.setAttribute(k, v); }); }
    (function add(list) { list.forEach(function (c) { if (Array.isArray(c)) add(c); else if (c == null || c === false) return; else el.appendChild(c instanceof Node ? c : document.createTextNode(String(c))); }); })(Array.prototype.slice.call(arguments, start));
    return el;
  };
  /** Replace an element's children. aio.mount(el, aio.h(...)) */
  aio.mount = function (el, node) { el.textContent = ''; if (node != null) el.appendChild(node instanceof Node ? node : document.createTextNode(String(node))); return el; };
})(window);
"""

    private val ROUTER_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  /** Hash router for multi-screen apps. aio.router({el, routes:{home:fn(el,go), settings:fn}, start:'home'}) */
  aio.router = function (o) {
    var el = o.el, routes = o.routes, cur = null;
    function name() { var h = (location.hash || '').replace(/^#/, ''); return /^[A-Za-z0-9-]+${'$'}/.test(h) && routes[h] ? h : (o.start || Object.keys(routes)[0]); }
    function render() { var n = name(); if (n === cur) return; cur = n; el.classList.remove('aio-route-in'); void el.offsetWidth; el.textContent = ''; var out = routes[n](el, aio.go); if (out instanceof Node) el.appendChild(out); else if (typeof out === 'string') el.innerHTML = out; el.classList.add('aio-route-in'); if (o.onChange) o.onChange(n); }
    aio._style('aio-route-css', '.aio-route-in{animation:aio-rt .38s cubic-bezier(.2,.8,.2,1)}@keyframes aio-rt{from{opacity:0;transform:translateX(14px)}}@media (prefers-reduced-motion:reduce){.aio-route-in{animation:none}}');
    g.addEventListener('hashchange', render); render();
    return { go: aio.go, current: function () { return cur; } };
  };
  aio.go = function (n) { try { location.hash = n; } catch (e) { } };
})(window);
"""

    private val CHARTS_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  function svg(w, h, label) { return '<svg viewBox="0 0 ' + w + ' ' + h + '" role="img" aria-label="' + aio.esc(label || 'Chart') + '" style="width:100%;height:auto;display:block;touch-action:none">'; }
  function fmt(o, v) { return (o && o.format) ? o.format(v) : aio.fmt.number(v); }
  /** aio.charts.line(el, {labels:[], values:[]}, {color, area:true, format}) with touch/hover tooltip and draw-in. */
  function line(el, data, o) {
    o = o || {}; var v = data.values, L = data.labels || v.map(function (_, i) { return String(i + 1); }), W = 640, H = 260, P = 30, mx = Math.max.apply(null, v), mn = Math.min.apply(null, v), col = o.color || aio.palette(1)[0], n = v.length;
    var sx = (W - P * 2) / Math.max(1, n - 1), sy = function (y) { return H - P - (y - mn) / ((mx - mn) || 1) * (H - P * 2); }, d = '';
    v.forEach(function (y, i) { d += (i ? 'L' : 'M') + (P + i * sx).toFixed(1) + ' ' + sy(y).toFixed(1); });
    var grid = ''; for (var k = 0; k < 4; k++) { var gy = P + k * (H - P * 2) / 3; grid += '<line x1="' + P + '" x2="' + (W - P) + '" y1="' + gy + '" y2="' + gy + '" stroke="var(--line,#ddd)" stroke-dasharray="3 5"/>'; }
    var id = 'g' + aio.uid();
    el.style.position = 'relative';
    el.innerHTML = svg(W, H, o.label || 'Line chart') + '<defs><linearGradient id="' + id + '" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="' + col + '" stop-opacity=".4"/><stop offset="1" stop-color="' + col + '" stop-opacity="0"/></linearGradient></defs>' + grid +
      (o.area === false ? '' : '<path d="' + d + 'L' + (W - P) + ' ' + (H - P) + 'L' + P + ' ' + (H - P) + 'Z" fill="url(#' + id + ')"/>') + '<path class="ln" d="' + d + '" fill="none" stroke="' + col + '" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/><circle class="dt" r="6" cx="-20" cy="-20" fill="var(--ice,#9fe8ff)" stroke="var(--bg,#fff)" stroke-width="3"/><rect class="hit" width="' + W + '" height="' + H + '" fill="transparent"/></svg><div class="tp" style="position:absolute;pointer-events:none;opacity:0;transition:opacity .15s;background:var(--text,#111);color:var(--bg,#fff);padding:5px 10px;border-radius:8px;font:12px var(--font,sans-serif);white-space:nowrap;transform:translate(-50%,-130%)"></div>';
    var s = el.querySelector('svg'), ln = el.querySelector('.ln'), dt = el.querySelector('.dt'), tp = el.querySelector('.tp'), hit = el.querySelector('.hit');
    var len = ln.getTotalLength ? ln.getTotalLength() : 0; if (len && !aio.reduceMotion()) { ln.style.strokeDasharray = len; ln.style.strokeDashoffset = len; ln.getBoundingClientRect(); ln.style.transition = 'stroke-dashoffset 1s ease'; ln.style.strokeDashoffset = 0; }
    function mv(e) { var r = s.getBoundingClientRect(), px = (e.clientX - r.left) / r.width * W, i = aio.clamp(Math.round((px - P) / sx), 0, n - 1), X = P + i * sx, Y = sy(v[i]); dt.setAttribute('cx', X); dt.setAttribute('cy', Y); tp.textContent = L[i] + ' · ' + fmt(o, v[i]); tp.style.left = (X / W * r.width) + 'px'; tp.style.top = (Y / H * r.height) + 'px'; tp.style.opacity = 1; }
    hit.addEventListener('pointermove', mv); hit.addEventListener('pointerdown', mv); hit.addEventListener('pointerleave', function () { tp.style.opacity = 0; });
    return el;
  }
  /** aio.charts.bar(el, {labels:[], values:[]}, {colors:[], multi:false, format}). One accent colour unless multi:true or colors given. */
  function bar(el, data, o) {
    o = o || {}; var v = data.values, L = data.labels || [], W = 320, H = 220, m = Math.max.apply(null, v) || 1, n = v.length, bw = Math.min(46, (W - 20) / n - 10), gap = (W - bw * n) / (n + 1), PL = aio.palette(n), s = svg(W, H, o.label || 'Bar chart');
    v.forEach(function (y, i) { var h = y / m * (H - 54), x = gap + i * (bw + gap), yy = H - 30 - h, c = (o.colors && o.colors[i]) || (o.multi ? PL[i] : PL[0]), dur = aio.reduceMotion() ? '0.001s' : '.7s';
      s += '<rect x="' + x + '" y="' + yy + '" width="' + bw + '" height="' + h + '" rx="8" fill="' + c + '"><animate attributeName="height" from="0" to="' + h + '" dur="' + dur + '" fill="freeze"/><animate attributeName="y" from="' + (H - 30) + '" to="' + yy + '" dur="' + dur + '" fill="freeze"/></rect><text x="' + (x + bw / 2) + '" y="' + (yy - 6) + '" text-anchor="middle" font-size="12" fill="var(--text,#111)">' + aio.esc(fmt(o, y)) + '</text><text x="' + (x + bw / 2) + '" y="' + (H - 10) + '" text-anchor="middle" font-size="11" fill="var(--muted,#667)">' + aio.esc(L[i] || '') + '</text>'; });
    el.innerHTML = s + '</svg>'; return el;
  }
  /** aio.charts.donut(el, {labels:[], values:[]}, {center:'text', colors:[]}) */
  function donut(el, data, o) {
    o = o || {}; var v = data.values, tot = v.reduce(function (a, b) { return a + b; }, 0) || 1, R = 70, C = 2 * Math.PI * R, off = 0, PL = aio.palette(v.length), s = svg(200, 200, o.label || 'Donut chart') + '<g transform="rotate(-90 100 100)">';
    v.forEach(function (y, i) { var l = y / tot * C; s += '<circle cx="100" cy="100" r="' + R + '" fill="none" stroke="' + ((o.colors && o.colors[i]) || PL[i]) + '" stroke-width="26" stroke-dasharray="' + l + ' ' + (C - l) + '" stroke-dashoffset="' + (-off) + '"><title>' + aio.esc((data.labels && data.labels[i]) || '') + ': ' + aio.esc(fmt(o, y)) + '</title></circle>'; off += l; });
    el.innerHTML = s + '</g>' + (o.center ? '<text x="100" y="106" text-anchor="middle" font-size="20" font-weight="700" fill="var(--text,#111)">' + aio.esc(o.center) + '</text>' : '') + '</svg>'; return el;
  }
  aio.charts = { line: line, bar: bar, donut: donut };
})(window);
"""

    private val JUICE_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  var _stopUntil = 0, _particles = [], _popups = [];
  function ensureCss() {
    aio._style('aio-juice-css',
      '@keyframes aio-flash-kf{0%{opacity:.78}100%{opacity:0}}' +
      '@keyframes aio-pop-kf{0%{transform:scale(.86)}55%{transform:scale(1.08)}100%{transform:scale(1)}}' +
      '@keyframes aio-shake-kf{0%,100%{transform:translate(0,0)}20%{transform:translate(-5px,2px)}40%{transform:translate(5px,-3px)}60%{transform:translate(-4px,-2px)}80%{transform:translate(3px,3px)}}' +
      '.aio-flash-ov{position:fixed;inset:0;pointer-events:none;z-index:9998;animation:aio-flash-kf .18s ease-out forwards}' +
      '.aio-jpop{animation:aio-pop-kf .22s cubic-bezier(.3,1.5,.5,1)}.aio-jshake{animation:aio-shake-kf .22s ease-out}');
  }
  aio.juice = {
    /** Brief impact freeze frame; returns true while frozen so game loop skips physics step. */
    hitstop: function (ms) { _stopUntil = Math.max(_stopUntil, performance.now() + (ms || 55)); },
    isFrozen: function () { return performance.now() < _stopUntil; },
    /** Screen shake on a DOM element (CSS) or call offset(intensity) inside Canvas draw. */
    shake: function (el, ms) {
      ensureCss();
      if (el && el.classList) { el.classList.remove('aio-jshake'); void el.offsetWidth; el.classList.add('aio-jshake'); setTimeout(function () { el.classList.remove('aio-jshake'); }, ms || 240); }
    },
    offset: function (mag) { var m = mag || 0; return { x: (Math.random() * 2 - 1) * m, y: (Math.random() * 2 - 1) * m }; },
    /** Punchy scale pop on score counters, cards, or buttons. */
    pop: function (el) { ensureCss(); if (el && el.classList) { el.classList.remove('aio-jpop'); void el.offsetWidth; el.classList.add('aio-jpop'); } },
    /** Brief full-screen impact flash. */
    flash: function (color, ms) {
      ensureCss(); if (aio.reduceMotion()) return;
      var d = document.createElement('div'); d.className = 'aio-flash-ov';
      d.style.background = color || '#FFFFFF'; d.style.animationDuration = (ms || 180) + 'ms';
      document.body.appendChild(d); setTimeout(function () { if (d.parentNode) d.parentNode.removeChild(d); }, (ms || 180) + 40);
    },
    /** Spawn pooled burst particles (sparks, confetti, impacts) for Canvas 2D games. */
    burst: function (x, y, count, o) {
      o = o || {}; var colors = o.colors || aio.palette(4), spd = o.speed || 220, life = o.life || 0.55;
      for (var i = 0; i < (count || 14); i++) {
        if (_particles.length > 320) _particles.shift();
        var ang = (o.angle !== undefined ? o.angle : Math.random() * Math.PI * 2) + (o.spread ? (Math.random() - 0.5) * o.spread : 0);
        var s = spd * (0.35 + Math.random() * 0.85);
        _particles.push({ x: x, y: y, vx: Math.cos(ang) * s, vy: Math.sin(ang) * s, r: (o.size || 3.5) * (0.6 + Math.random() * 0.9), life: life * (0.65 + Math.random() * 0.6), max: life, c: colors[i % colors.length], g: o.gravity === undefined ? 280 : o.gravity });
      }
    },
    /** Spawn crisp floating score/damage/combo text popup. */
    floatText: function (x, y, text, o) {
      o = o || {}; _popups.push({ x: x, y: y, vy: o.vy || -68, text: String(text), c: o.color || '#FFFFFF', size: o.size || 18, life: o.life || 0.72, max: o.life || 0.72 });
      if (_popups.length > 48) _popups.shift();
    },
    /** Advance and paint all active particles & popups on your 2D canvas context. */
    stepAndDraw: function (ctx, dt) {
      var i, p;
      for (i = _particles.length - 1; i >= 0; i--) {
        p = _particles[i]; p.life -= dt; if (p.life <= 0) { _particles.splice(i, 1); continue; }
        p.vy += p.g * dt; p.x += p.vx * dt; p.y += p.vy * dt;
        ctx.globalAlpha = Math.max(0, p.life / p.max); ctx.fillStyle = p.c;
        ctx.beginPath(); ctx.arc(p.x, p.y, Math.max(0.8, p.r * (p.life / p.max)), 0, Math.PI * 2); ctx.fill();
      }
      ctx.textAlign = 'center'; ctx.textBaseline = 'middle';
      for (i = _popups.length - 1; i >= 0; i--) {
        p = _popups[i]; p.life -= dt; if (p.life <= 0) { _popups.splice(i, 1); continue; }
        p.y += p.vy * dt; p.vy *= 0.94;
        var a = Math.max(0, p.life / p.max); ctx.globalAlpha = a;
        ctx.font = '800 ' + Math.round(p.size * (0.9 + (1 - a) * 0.25)) + 'px var(--disp,system-ui,sans-serif)';
        ctx.lineWidth = 4; ctx.strokeStyle = 'rgba(0,0,0,0.65)'; ctx.strokeText(p.text, p.x, p.y);
        ctx.fillStyle = p.c; ctx.fillText(p.text, p.x, p.y);
      }
      ctx.globalAlpha = 1;
    },
    clear: function () { _particles.length = 0; _popups.length = 0; _stopUntil = 0; }
  };
})(window);
"""

    private val TIMELINE_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  /**
   * Keyframe motion choreography timeline (for showreels, intros, cutscenes, style shifts).
   * aio.timeline([{at:0, dur:500, ease:'outBack', onUpdate:fn(v,p), onStart:fn}], {loop:false, onDone:fn})
   */
  aio.timeline = function (tracks, opts) {
    opts = opts || {}; var list = (tracks || []).map(function (tr) { return Object.assign({ _started: false, _done: false }, tr); });
    var total = list.reduce(function (m, tr) { return Math.max(m, (tr.at || 0) + (tr.dur || 0)); }, 0);
    var raf = 0, playing = false, tStart = 0, elapsed = 0;
    function applyAt(ms) {
      list.forEach(function (tr) {
        var at = tr.at || 0, dur = Math.max(1, tr.dur || 1);
        if (ms >= at && !tr._started) { tr._started = true; if (tr.onStart) tr.onStart(); }
        if (ms >= at && !tr._done) {
          var p = Math.min(1, Math.max(0, (ms - at) / dur));
          var easeFn = typeof tr.ease === 'function' ? tr.ease : ((aio.ease && aio.ease[tr.ease]) || function (t) { return 1 - Math.pow(1 - t, 3); });
          if (tr.onUpdate) tr.onUpdate(easeFn(p), p);
          if (p >= 1) { tr._done = true; if (tr.onDone) tr.onDone(); }
        }
      });
    }
    function resetFlags() { list.forEach(function (tr) { tr._started = false; tr._done = false; }); }
    function tick(now) {
      if (!playing) return; elapsed = now - tStart; applyAt(elapsed);
      if (elapsed >= total) {
        if (opts.loop) { resetFlags(); tStart = now; elapsed = 0; raf = requestAnimationFrame(tick); }
        else { playing = false; if (opts.onDone) opts.onDone(); }
      } else raf = requestAnimationFrame(tick);
    }
    return {
      play: function () { if (playing) return this; playing = true; tStart = performance.now() - elapsed; raf = requestAnimationFrame(tick); return this; },
      pause: function () { playing = false; cancelAnimationFrame(raf); return this; },
      seek: function (ms) { elapsed = Math.max(0, Math.min(total, ms)); resetFlags(); applyAt(elapsed); return this; },
      restart: function () { resetFlags(); elapsed = 0; playing = false; return this.play(); },
      duration: function () { return total; }
    };
  };
})(window);
"""

    private val NET_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  var ALPHA = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  var _room = null, _bc = null, _self = { id: 'p_' + aio.uid(), name: 'Player', isHost: false }, _players = [], _handlers = {};
  function genCode() { var s = ''; for (var i = 0; i < 6; i++) s += ALPHA[Math.floor(Math.random() * ALPHA.length)]; return s; }
  function emit(type, payload, senderId) { (_handlers[type] || []).forEach(function (fn) { try { fn(payload, senderId); } catch (e) { } }); }
  function nativeLib() { return g.AIONativeLib || (g.AIO && g.AIO.net) || null; }
  function mode() { if (nativeLib() && nativeLib().createRoom) return 'native-bridge'; if (typeof BroadcastChannel !== 'undefined') return 'broadcast-local'; return 'solo-bot'; }
  function openChannel(code) {
    if (_bc) { try { _bc.close(); } catch (e) { } _bc = null; }
    if (typeof BroadcastChannel !== 'undefined') {
      try {
        _bc = new BroadcastChannel('aio_room_' + code);
        _bc.onmessage = function (ev) {
          var d = ev.data || {}; if (d.senderId === _self.id) return;
          if (d.type === '__join' && d.payload && !_players.some(function (p) { return p.id === d.payload.id; })) { _players.push(d.payload); emit('players', _players.slice(), d.senderId); }
          else if (d.type === '__leave') { _players = _players.filter(function (p) { return p.id !== d.senderId; }); emit('players', _players.slice(), d.senderId); }
          else emit(d.type, d.payload, d.senderId);
        };
      } catch (e) { }
    }
  }
  /** Unified room-code multiplayer helper backed by Android AIONativeLib bridge, BroadcastChannel, or honest solo-bot mode. */
  aio.net = {
    mode: mode,
    roomCode: function () { return _room; },
    self: function () { return _self; },
    players: function () { return _players.slice(); },
    createRoom: function (opts) {
      opts = opts || {}; _self.name = opts.name || 'Host'; _self.isHost = true;
      var nl = nativeLib();
      _room = (nl && nl.createRoom) ? String(nl.createRoom(_self.name) || genCode()) : genCode();
      _players = [Object.assign({}, _self)]; openChannel(_room); emit('players', _players.slice(), _self.id);
      return _room;
    },
    joinRoom: function (code, opts) {
      opts = opts || {}; var norm = String(code || '').trim().toUpperCase(); if (!norm) return false;
      _self.name = opts.name || 'Guest'; _self.isHost = false;
      var nl = nativeLib();
      if (nl && nl.joinRoom && !nl.joinRoom(norm, _self.name)) { _room = null; return false; }
      _room = norm;
      _players = [Object.assign({}, _self)]; openChannel(_room);
      this.send('__join', Object.assign({}, _self));
      emit('players', _players.slice(), _self.id); return true;
    },
    send: function (type, payload) {
      if (!_room) return false;
      var nl = nativeLib();
      if (nl && nl.sendPacket) { try { nl.sendPacket(type, JSON.stringify(payload || {})); } catch (e) { } }
      if (_bc) { try { _bc.postMessage({ room: _room, senderId: _self.id, type: type, payload: payload }); } catch (e) { } }
      return true;
    },
    on: function (type, fn) { if (!_handlers[type]) _handlers[type] = []; _handlers[type].push(fn); return function () { _handlers[type] = (_handlers[type] || []).filter(function (f) { return f !== fn; }); }; },
    leave: function () {
      if (!_room) return;
      var nl = nativeLib(); if (nl && nl.leaveRoom) { try { nl.leaveRoom(); } catch (e) { } }
      if (_bc) { try { _bc.postMessage({ room: _room, senderId: _self.id, type: '__leave' }); _bc.close(); } catch (e) { } _bc = null; }
      _room = null; _players = []; emit('players', [], _self.id);
    }
  };
})(window);
"""

    private val BIND_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  /** Declarative HTML/CSS hooks: data-aio-sfx, data-aio-haptic, data-aio-juice, data-aio-share, data-aio-action. */
  function wire() {
    document.addEventListener('pointerdown', function (e) {
      var el = e.target && e.target.closest ? e.target.closest('[data-aio-sfx],[data-aio-haptic],[data-aio-juice],[data-aio-share],[data-aio-action]') : null;
      if (!el) return;
      var sfx = el.getAttribute('data-aio-sfx'); if (sfx && aio.sfx) aio.sfx.play(sfx);
      var hap = el.getAttribute('data-aio-haptic'); if (hap && aio.haptic) aio.haptic(hap);
      var jc = el.getAttribute('data-aio-juice');
      if (jc && aio.juice) { if (jc === 'pop') aio.juice.pop(el); else if (jc === 'shake') aio.juice.shake(document.body); else if (jc === 'flash') aio.juice.flash('#ffffff', 140); }
      if (el.hasAttribute('data-aio-share')) {
        var text = el.getAttribute('data-aio-share') || document.title;
        if (g.AIO && g.AIO.share) g.AIO.share(document.title, text);
        else if (navigator.share) navigator.share({ title: document.title, text: text }).catch(function () {});
        else if (aio.toast) aio.toast('Share text ready');
      }
      var act = el.getAttribute('data-aio-action');
      if (act && g.AIONativeLib && g.AIONativeLib.triggerAction) { try { g.AIONativeLib.triggerAction(act); } catch (er) { } }
    }, true);
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', wire); else wire();
})(window);
"""

    private val VECTOR_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  var NS = 'http://www.w3.org/2000/svg';
  function samplePath(d, n) {
    n = Math.max(8, n || 64);
    var p = document.createElementNS(NS, 'path');
    p.setAttribute('d', d);
    var len = 0; try { len = p.getTotalLength(); } catch (e) { len = 0; }
    var pts = [];
    for (var i = 0; i < n; i++) {
      var pt = len > 0 ? p.getPointAtLength((i / (n - 1)) * len) : { x: 0, y: 0 };
      pts.push([pt.x, pt.y]);
    }
    return pts;
  }
  function ptsToD(pts, close) {
    if (!pts.length) return '';
    var s = 'M' + pts[0][0].toFixed(2) + ',' + pts[0][1].toFixed(2);
    for (var i = 1; i < pts.length; i++) s += ' L' + pts[i][0].toFixed(2) + ',' + pts[i][1].toFixed(2);
    return close ? s + ' Z' : s;
  }
  function easeVal(t, name) {
    if (name === 'inOut') return t < .5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2;
    if (name === 'outBack') { var c1 = 1.70158, c3 = c1 + 1; return 1 + c3 * Math.pow(t - 1, 3) + c1 * Math.pow(t - 1, 2); }
    return 1 - Math.pow(1 - t, 3);
  }
  /** Offline vector animation kit: draw-on, path morphing, springs, and articulated 2D rigs. */
  aio.vector = {
    drawPath: function (el, ms, opts) {
      if (!el || !el.getTotalLength) return Promise.resolve();
      opts = opts || {}; ms = Math.max(1, ms || 650);
      var len = 0; try { len = el.getTotalLength(); } catch (e) { return Promise.resolve(); }
      if (!isFinite(len) || len <= 0) return Promise.resolve();
      el.style.strokeDasharray = String(len);
      el.style.strokeDashoffset = opts.reverse ? '0' : String(len);
      var t0 = performance.now();
      return new Promise(function (res) {
        function tick(now) {
          var p = aio.clamp((now - t0) / ms, 0, 1), e = easeVal(p, opts.ease);
          el.style.strokeDashoffset = String(opts.reverse ? len * e : len * (1 - e));
          if (p < 1) requestAnimationFrame(tick); else res();
        }
        requestAnimationFrame(tick);
      });
    },
    morph: function (fromD, toD, samples) {
      var a = samplePath(fromD, samples || 64), b = samplePath(toD, samples || 64);
      var close = /[Zz]\s*${'$'}/.test(fromD) || /[Zz]\s*${'$'}/.test(toD);
      return function (t) {
        var u = aio.clamp(isFinite(t) ? t : 0, 0, 1), out = [];
        for (var i = 0; i < a.length; i++) out.push([a[i][0] + (b[i][0] - a[i][0]) * u, a[i][1] + (b[i][1] - a[i][1]) * u]);
        return ptsToD(out, close);
      };
    },
    animateMorph: function (el, fromD, toD, ms, opts) {
      if (!el) return Promise.resolve();
      opts = opts || {}; ms = Math.max(1, ms || 520);
      var fn = aio.vector.morph(fromD, toD, opts.samples || 64), t0 = performance.now();
      return new Promise(function (res) {
        function tick(now) {
          var p = aio.clamp((now - t0) / ms, 0, 1);
          el.setAttribute('d', fn(easeVal(p, opts.ease)));
          if (p < 1) requestAnimationFrame(tick); else res();
        }
        requestAnimationFrame(tick);
      });
    },
    spring: function (opts) {
      opts = opts || {};
      var k = opts.stiffness === undefined ? 220 : opts.stiffness, d = opts.damping === undefined ? 18 : opts.damping, m = Math.max(0.01, opts.mass || 1);
      var x = isFinite(opts.value) ? opts.value : 0, v = 0, target = x;
      return {
        to: function (n) { if (isFinite(n)) target = n; return this; },
        get: function () { return x; },
        step: function (dt) {
          var h = aio.clamp(dt === undefined ? 0.016 : dt, 0, 0.05);
          if (h === 0) return x;
          var f = -k * (x - target) - d * v;
          v += (f / m) * h; x += v * h;
          return x;
        }
      };
    },
    rig: function (joints) {
      var map = {}; (joints || []).forEach(function (j) { map[j.id] = Object.assign({ x: 0, y: 0, rot: 0, sx: 1, sy: 1, len: 0, parent: null }, j); });
      function solveOne(id, cache, visiting) {
        if (cache[id]) return cache[id];
        var j = map[id]; if (!j || visiting[id]) return { wx: 0, wy: 0, wrot: 0, wsx: 1, wsy: 1, ex: 0, ey: 0, len: 0 };
        visiting[id] = true;
        var p = j.parent ? solveOne(j.parent, cache, visiting) : { wx: 0, wy: 0, wrot: 0, wsx: 1, wsy: 1 };
        delete visiting[id];
        var c = Math.cos(p.wrot), s = Math.sin(p.wrot), lx = j.x * p.wsx, ly = j.y * p.wsy;
        var wx = p.wx + (lx * c - ly * s), wy = p.wy + (lx * s + ly * c), wrot = p.wrot + j.rot;
        var wsx = p.wsx * (j.sx === undefined ? 1 : j.sx), wsy = p.wsy * (j.sy === undefined ? 1 : j.sy);
        var ex = wx + Math.cos(wrot) * j.len * wsx, ey = wy + Math.sin(wrot) * j.len * wsy;
        cache[id] = { id: id, wx: wx, wy: wy, wrot: wrot, wsx: wsx, wsy: wsy, ex: ex, ey: ey, len: j.len };
        return cache[id];
      }
      return {
        joints: map,
        set: function (id, patch) { if (map[id]) Object.assign(map[id], patch); },
        solve: function () { var out = {}; Object.keys(map).forEach(function (id) { solveOne(id, out, {}); }); return out; },
        sway: function (id, time, freq, amp, phase) { if (map[id]) map[id].rot = Math.sin(time * (freq || 2) + (phase || 0)) * (amp || 0.14); }
      };
    }
  };
})(window);
"""

    private val SPATIAL_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  var ctx = null, master = null, reverb = null, hbTimer = null, drone = null;
  function ensure() {
    if (ctx) { if (ctx.state === 'suspended') ctx.resume().catch(function () {}); return ctx; }
    var AC = g.AudioContext || g.webkitAudioContext; if (!AC) return null;
    ctx = new AC(); master = ctx.createGain(); master.gain.value = 0.85;
    reverb = ctx.createConvolver(); reverb.buffer = makeImpulse('corridor', 2.4, 3.6);
    var revGain = ctx.createGain(); revGain.gain.value = 0.35;
    reverb.connect(revGain); revGain.connect(master); master.connect(ctx.destination);
    return ctx;
  }
  function makeImpulse(preset, dur, decay) {
    var p = { smallroom: [0.9, 5.5], corridor: [2.6, 3.4], cavern: [4.2, 2.2], metal: [1.5, 4.2] }[preset] || [dur || 2.0, decay || 3.5];
    var c = ctx || ensure(); if (!c) return null;
    var sr = c.sampleRate, len = Math.floor(sr * p[0]), buf = c.createBuffer(2, len, sr);
    for (var ch = 0; ch < 2; ch++) {
      var data = buf.getChannelData(ch);
      for (var i = 0; i < len; i++) data[i] = (Math.random() * 2 - 1) * Math.exp(-p[1] * (i / len));
    }
    return buf;
  }
  /** Offline 3D HRTF spatial audio + procedural reverb + wall occlusion + horror heartbeat/drone. */
  aio.spatial = {
    init: function () { return !!ensure(); },
    setRoom: function (preset, dur, decay) { var c = ensure(); if (c && reverb) reverb.buffer = makeImpulse(preset, dur, decay); },
    setListener: function (pos, fwd, up) {
      var c = ensure(); if (!c) return; var l = c.listener;
      pos = pos || [0, 0, 0]; fwd = fwd || [0, 0, -1]; up = up || [0, 1, 0];
      if (l.positionX) { l.positionX.value = pos[0]; l.positionY.value = pos[1]; l.positionZ.value = pos[2]; l.forwardX.value = fwd[0]; l.forwardY.value = fwd[1]; l.forwardZ.value = fwd[2]; l.upX.value = up[0]; l.upY.value = up[1]; l.upZ.value = up[2]; }
      else if (l.setPosition) { l.setPosition(pos[0], pos[1], pos[2]); l.setOrientation(fwd[0], fwd[1], fwd[2], up[0], up[1], up[2]); }
    },
    createSource: function (opts) {
      var c = ensure(); if (!c) return null; opts = opts || {};
      var filter = c.createBiquadFilter(); filter.type = 'lowpass'; filter.frequency.value = opts.cutoff || 14000; filter.Q.value = 1.2;
      var panner = c.createPanner(); panner.panningModel = 'HRTF'; panner.distanceModel = 'inverse';
      panner.refDistance = opts.refDistance || 1.2; panner.maxDistance = opts.maxDistance || 40; panner.rolloffFactor = opts.rolloff || 1.4;
      var dry = c.createGain(); dry.gain.value = opts.gain === undefined ? 0.9 : opts.gain;
      filter.connect(panner); panner.connect(dry); dry.connect(master); panner.connect(reverb);
      function setPos(x, y, z) {
        if (panner.positionX) { panner.positionX.value = x; panner.positionY.value = y; panner.positionZ.value = z; }
        else if (panner.setPosition) panner.setPosition(x, y, z);
      }
      if (opts.pos) setPos(opts.pos[0], opts.pos[1], opts.pos[2]);
      return {
        input: filter, filter: filter, panner: panner, gain: dry,
        setPos: setPos,
        setOcclusion: function (occ) {
          var v = isFinite(occ) ? aio.clamp(occ, 0, 1) : 0;
          var f = 14000 * Math.pow(0.025, v);
          filter.frequency.setTargetAtTime(Math.max(220, f), c.currentTime, 0.06);
        },
        playTone: function (freq, dur, wave) {
          var o = c.createOscillator(), g = c.createGain(), t = c.currentTime;
          o.type = wave || 'sawtooth'; o.frequency.setValueAtTime(Math.max(20, freq || 120), t);
          g.gain.setValueAtTime(0.001, t); g.gain.exponentialRampToValueAtTime(0.35, t + 0.02); g.gain.exponentialRampToValueAtTime(0.001, t + Math.max(0.04, dur || 0.45));
          o.connect(g); g.connect(filter); o.start(t); o.stop(t + Math.max(0.04, dur || 0.45) + 0.05);
        },
        dispose: function () { try { dry.disconnect(); panner.disconnect(); filter.disconnect(); } catch (e) { } }
      };
    },
    heartbeat: function (bpm, intensity) {
      var c = ensure(); if (!c) return; aio.spatial.stopHeartbeat();
      bpm = aio.clamp(bpm || 72, 40, 175); intensity = aio.clamp(intensity === undefined ? 0.5 : intensity, 0.05, 1);
      var interval = 60000 / bpm;
      function beat(at, vol, f) {
        var o = c.createOscillator(), gn = c.createGain(); o.type = 'sine';
        o.frequency.setValueAtTime(f, at); o.frequency.exponentialRampToValueAtTime(28, at + 0.14);
        gn.gain.setValueAtTime(0.001, at); gn.gain.linearRampToValueAtTime(vol * intensity, at + 0.02); gn.gain.exponentialRampToValueAtTime(0.001, at + 0.18);
        o.connect(gn); gn.connect(master); o.start(at); o.stop(at + 0.22);
      }
      function loop() { if (document.hidden) return; var t = c.currentTime; beat(t, 0.6, 78); beat(t + 0.22, 0.42, 64); }
      loop(); hbTimer = setInterval(loop, interval);
    },
    stopHeartbeat: function () { if (hbTimer) { clearInterval(hbTimer); hbTimer = null; } },
    drone: function (fear01) {
      var c = ensure(); if (!c) return; var f = aio.clamp(isFinite(fear01) ? fear01 : 0.4, 0, 1);
      if (!drone) {
        var o1 = c.createOscillator(), o2 = c.createOscillator(), lp = c.createBiquadFilter(), gn = c.createGain();
        o1.type = 'sawtooth'; o2.type = 'triangle'; o1.frequency.value = 41.2; o2.frequency.value = 42.1;
        lp.type = 'lowpass'; lp.frequency.value = 180; gn.gain.value = 0.001;
        o1.connect(lp); o2.connect(lp); lp.connect(gn); gn.connect(master); gn.connect(reverb);
        o1.start(); o2.start(); drone = { o1: o1, o2: o2, lp: lp, gn: gn };
      }
      drone.o2.frequency.setTargetAtTime(41.2 + 0.8 + f * 4.5, c.currentTime, 0.3);
      drone.lp.frequency.setTargetAtTime(140 + f * 520, c.currentTime, 0.25);
      drone.gn.gain.setTargetAtTime(0.04 + f * 0.16, c.currentTime, 0.25);
    },
    stopDrone: function () { if (drone) { try { drone.o1.stop(); drone.o2.stop(); drone.gn.disconnect(); } catch (e) { } drone = null; } },
    stopAll: function () { aio.spatial.stopHeartbeat(); aio.spatial.stopDrone(); }
  };
  document.addEventListener('visibilitychange', function () {
    if (!ctx) return;
    if (document.hidden && ctx.state === 'running') { try { ctx.suspend(); } catch (e) { } }
    else if (!document.hidden && ctx.state === 'suspended') { try { ctx.resume(); } catch (e) { } }
  });
})(window);
"""

    private val STAGE3D_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
  function copyVec3(dst, src) {
    if (!src) return;
    if (typeof src.x === 'number') dst.set(src.x, src.y || 0, src.z || 0);
    else if (Array.isArray(src)) dst.set(src[0] || 0, src[1] || 0, src[2] || 0);
  }
  /** Three.js companion for seamless 2D<->3D matrix transitions, HD-2D sprites & horror rigs. */
  aio.stage3d = {
    createHybridCamera: function (THREE, w, h, opts) {
      opts = opts || {}; var aspect = w / Math.max(1, h), zoom = opts.orthoSize || 12;
      var ortho = new THREE.OrthographicCamera(-zoom * aspect, zoom * aspect, zoom, -zoom, 0.1, opts.far || 400);
      var persp = new THREE.PerspectiveCamera(opts.fov || 58, aspect, 0.1, opts.far || 400);
      ortho.position.set(opts.orthoPos ? opts.orthoPos[0] : 0, opts.orthoPos ? opts.orthoPos[1] : 0, opts.orthoPos ? opts.orthoPos[2] : 40);
      persp.position.set(opts.perspPos ? opts.perspPos[0] : 0, opts.perspPos ? opts.perspPos[1] : 7, opts.perspPos ? opts.perspPos[2] : 18);
      ortho.lookAt(0, 0, 0); persp.lookAt(0, 0, 0);
      var cam = persp.clone(), mode = opts.startMode === 'ortho' ? 'ortho' : 'persp', animId = 0;
      function updateInverse() {
        if (cam.projectionMatrixInverse && cam.projectionMatrixInverse.copy) {
          cam.projectionMatrixInverse.copy(cam.projectionMatrix).invert();
        }
      }
      function syncInstant() {
        var src = mode === 'ortho' ? ortho : persp; src.updateProjectionMatrix();
        cam.position.copy(src.position); cam.quaternion.copy(src.quaternion); cam.projectionMatrix.copy(src.projectionMatrix);
        updateInverse();
      }
      syncInstant();
      return {
        camera: cam, ortho: ortho, persp: persp, getMode: function () { return mode; },
        resize: function (nw, nh) {
          animId++;
          var a = nw / Math.max(1, nh);
          ortho.left = -zoom * a; ortho.right = zoom * a; ortho.top = zoom; ortho.bottom = -zoom; ortho.updateProjectionMatrix();
          persp.aspect = a; persp.updateProjectionMatrix(); syncInstant();
        },
        transition: function (nextMode, ms) {
          mode = nextMode === 'ortho' ? 'ortho' : 'persp'; ms = Math.max(1, ms || 950);
          var target = mode === 'ortho' ? ortho : persp; target.updateProjectionMatrix();
          var m0 = cam.projectionMatrix.clone(), p0 = cam.position.clone(), q0 = cam.quaternion.clone();
          var t0 = performance.now(), myId = ++animId;
          return new Promise(function (resolve) {
            function tick(now) {
              if (myId !== animId) return resolve(false);
              var u = aio.clamp((now - t0) / ms, 0, 1);
              var e = u < 0.5 ? 2 * u * u : -1 + (4 - 2 * u) * u;
              for (var i = 0; i < 16; i++) cam.projectionMatrix.elements[i] = m0.elements[i] + (target.projectionMatrix.elements[i] - m0.elements[i]) * e;
              updateInverse();
              cam.position.lerpVectors(p0, target.position, e);
              cam.quaternion.slerpQuaternions(q0, target.quaternion, e);
              if (u < 1) requestAnimationFrame(tick); else resolve(true);
            }
            requestAnimationFrame(tick);
          });
        }
      };
    },
    hd2dSprite: function (THREE, texture, opts) {
      opts = opts || {};
      if (opts.pixel !== false && texture) { texture.magFilter = THREE.NearestFilter; texture.minFilter = THREE.NearestFilter; texture.needsUpdate = true; }
      var mat = new THREE.MeshStandardMaterial({ map: texture || null, transparent: true, alphaTest: opts.alphaTest === undefined ? 0.5 : opts.alphaTest, side: THREE.DoubleSide, roughness: 0.85, metalness: 0.05 });
      var mesh = new THREE.Mesh(new THREE.PlaneGeometry(opts.w || 2, opts.h || 2), mat);
      mesh.castShadow = opts.castShadow !== false; mesh.receiveShadow = opts.receiveShadow !== false;
      return mesh;
    },
    horrorRig: function (THREE, scene, opts) {
      opts = opts || {};
      scene.fog = new THREE.FogExp2(opts.fogColor || 0x05070a, opts.fogDensity || 0.055);
      var ambient = new THREE.AmbientLight(opts.ambientColor || 0x0d1520, opts.ambientIntensity || 0.35);
      var bulb = new THREE.SpotLight(opts.bulbColor || 0xffaa66, opts.bulbIntensity || 6, 36, Math.PI / 4, 0.55, 1.8);
      bulb.position.set(0, 12, 0); bulb.castShadow = true; bulb.shadow.bias = -0.0002;
      var flash = new THREE.SpotLight(opts.flashColor || 0xfff5e0, 9, 34, Math.PI / 5.5, 0.45, 1.4);
      flash.castShadow = true; flash.shadow.bias = -0.0002;
      scene.add(ambient, bulb, flash, flash.target);
      return {
        ambient: ambient, bulb: bulb, flashlight: flash,
        setFlashlightOn: function (on) { flash.visible = !!on; },
        aimFlashlight: function (pos, lookAt) { copyVec3(flash.position, pos); copyVec3(flash.target.position, lookAt); flash.target.updateMatrixWorld(); },
        update: function (time, flickerChance) {
          var ch = flickerChance === undefined ? 0.06 : flickerChance;
          if (Math.random() < ch) bulb.intensity = (opts.bulbIntensity || 6) * (0.2 + Math.random() * 1.15);
          else bulb.intensity += ((opts.bulbIntensity || 6) - bulb.intensity) * 0.14;
          bulb.position.x = Math.sin(time * 0.7) * 0.18;
        }
      };
    }
  };
})(window);
"""

    /** Module name -> source, in injection order (core is added automatically). */
    val MODULES: Map<String, String> = linkedMapOf(
        "store" to STORE_JS,
        "ui" to UI_JS,
        "sfx" to SFX_JS,
        "motion" to MOTION_JS,
        "juice" to JUICE_JS,
        "timeline" to TIMELINE_JS,
        "vector" to VECTOR_JS,
        "spatial" to SPATIAL_JS,
        "stage3d" to STAGE3D_JS,
        "net" to NET_JS,
        "gesture" to GESTURE_JS,
        "dom" to DOM_JS,
        "router" to ROUTER_JS,
        "charts" to CHARTS_JS,
        "bind" to BIND_JS
    )

    /** Calls that pull a module in even when the author forgot `@use`. */
    private val TRIGGERS: Map<String, Regex> = mapOf(
        "store" to Regex("aio\\.store\\s*\\("),
        "ui" to Regex("aio\\.(?:toast|dialog|confirm|prompt)\\s*\\("),
        "sfx" to Regex("aio\\.(?:sfx|haptic)\\b|data-aio-sfx\\s*="),
        "motion" to Regex("aio\\.(?:tween|ease|countUp|reveal|squish)\\b"),
        "juice" to Regex("aio\\.juice\\b|data-aio-juice\\s*="),
        "timeline" to Regex("aio\\.timeline\\s*\\("),
        "vector" to Regex("aio\\.vector\\b"),
        "spatial" to Regex("aio\\.spatial\\b"),
        "stage3d" to Regex("aio\\.stage3d\\b"),
        "net" to Regex("aio\\.net\\b|@multiplayer\\b"),
        "gesture" to Regex("aio\\.(?:swipe|hold)\\s*\\("),
        "dom" to Regex("aio\\.(?:h|mount)\\s*\\("),
        "router" to Regex("aio\\.(?:router|go)\\s*\\("),
        "charts" to Regex("aio\\.charts\\b"),
        "bind" to Regex("data-aio-(?:sfx|haptic|juice|share|action)\\s*=")
    )

    /** Names in `@use` that are not modules (so the compiler can say so). */
    fun unknown(declared: Collection<String>): List<String> =
        declared.filter { it != "all" && it != "core" && it != "three" && it != "3d" && it !in MODULES }

    /** The JavaScript to inject for the declared modules plus any detected from [code]; empty if none. */
    fun bundleFor(declared: Collection<String>, code: String): String {
        val wanted = linkedSetOf<String>()
        if ("all" in declared) wanted.addAll(MODULES.keys)
        declared.filterTo(wanted) { it in MODULES }
        TRIGGERS.forEach { (name, rx) -> if (rx.containsMatchIn(code)) wanted.add(name) }
        // Declarative bindings call sfx/juice/haptic when attributes are present
        if ("bind" in wanted) {
            if (code.contains("data-aio-sfx") || code.contains("data-aio-haptic")) wanted.add("sfx")
            if (code.contains("data-aio-juice")) wanted.add("juice")
        }
        if (wanted.isEmpty() && !Regex("\\baio\\.").containsMatchIn(code)) return ""
        return buildString {
            append(CORE).append('\n')
            MODULES.forEach { (name, src) -> if (name in wanted) append(src).append('\n') }
        }
    }

    /** The prompt section that teaches the model what the kit offers. */
    val PROMPT: String = "AIO KIT v2.1 (offline, auto-loaded on use; prefer over boilerplate): " +
        "aio.store(key, initial) persistent state; " +
        "aio.toast/dialog/confirm/prompt (Promises, never alert/confirm/prompt); " +
        "aio.sfx.play('click|pop|success|error|coin|whoosh|level|hit') + parametric aio.sfx.fx({freq,slide,dur,wave,noise,combo,pitchVar}) + aio.haptic('light|medium|heavy|success|error'); " +
        "aio.juice (hitstop, isFrozen, shake(el), offset(mag), pop(el), flash(color,ms), burst(x,y,n,opts), floatText(x,y,txt,opts), stepAndDraw(ctx,dt)); " +
        "aio.timeline([{at,dur,ease,onUpdate,onStart}],{loop,onDone}) for motion choreography, intros & style shifts; " +
        "aio.vector (drawPath(el,ms,opts), morph(fromD,toD,samples), animateMorph(el,fromD,toD,ms), spring({stiffness,damping}), rig(joints) with sway) for 100% offline vector rigs & SVG morphing; " +
        "aio.spatial (init, setRoom('smallroom|corridor|cavern|metal'), setListener, createSource -> setPos/setOcclusion(0..1)/playTone, heartbeat(bpm,intensity), drone(fear01)) for HRTF 3D horror audio; " +
        "aio.stage3d (createHybridCamera(THREE,w,h) for smooth ortho<->persp matrix transitions, hd2dSprite(THREE,tex,opts), horrorRig(THREE,scene) with FogExp2 + flickering spot + flashlight); " +
        "aio.net (createRoom, joinRoom, send, on, players, leave, mode) for honest room-code multiplayer bridged to Kotlin AIONativeLib / BroadcastChannel / solo-bot; " +
        "Declarative HTML hooks: data-aio-sfx, data-aio-haptic, data-aio-juice='pop|shake|flash', data-aio-share, data-aio-action; " +
        "aio.tween, aio.countUp, aio.reveal, aio.squish, aio.charts.line|bar|donut, aio.router, aio.swipe, aio.h, aio.palette(n). " +
        "Header directives: @kind, @title, @subtitle, @orientation landscape|portrait|auto, @aspect 16:9|9:16|auto, @fps 60, @multiplayer local|room|p2p|colyseus|off, @target web|itch|crazygames|poki|android, @palette #accent [#accent2] dark|light warm|cool|neutral, @use vector,spatial,stage3d,juice,timeline,net,sfx,three, @lib gsap,anime,flubber,rive,dotlottie,rough,paper,two,pixi, @theme, @font. " +
        "Optional <native lang=\"kotlin|java\" file=\"GameHook.kt\"> blocks export straight into the generated Android/Kotlin/Java library."
}
