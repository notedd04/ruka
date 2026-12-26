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
    function rewind() {
      list.slice().sort(function (a, b) { return (b.at || 0) - (a.at || 0); }).forEach(function (tr) {
        if (tr._started && tr.onUpdate) tr.onUpdate(0, 0);
      });
      resetFlags();
    }
    function tick(now) {
      if (!playing) return; elapsed = now - tStart; applyAt(elapsed);
      if (elapsed >= total) {
        if (opts.loop) { resetFlags(); tStart = now; elapsed = 0; raf = requestAnimationFrame(tick); }
        else { playing = false; if (opts.onDone) opts.onDone(); }
      } else raf = requestAnimationFrame(tick);
    }
    return {
      play: function () { if (playing) return this; if (total > 0 && elapsed >= total) { rewind(); elapsed = 0; } playing = true; tStart = performance.now() - elapsed; raf = requestAnimationFrame(tick); return this; },
      pause: function () { playing = false; cancelAnimationFrame(raf); return this; },
      seek: function (ms) { elapsed = Math.max(0, Math.min(total, +ms || 0)); rewind(); applyAt(elapsed); tStart = performance.now() - elapsed; return this; },
      restart: function () { cancelAnimationFrame(raf); rewind(); elapsed = 0; playing = false; return this.play(); },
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
  function alignPts(a, b, closed) {
    var n = a.length;
    function mid(p) { var x = 0, y = 0; p.forEach(function (q) { x += q[0]; y += q[1]; }); return [x / p.length, y / p.length]; }
    var ca = mid(a), cb = mid(b), best = b, low = Infinity;
    [b, b.slice().reverse()].forEach(function (c) {
      for (var s = 0; s < (closed ? n : 1); s++) {
        var cost = 0;
        for (var i = 0; i < n; i++) {
          var q = c[(i + s) % n], dx = a[i][0] - ca[0] - q[0] + cb[0], dy = a[i][1] - ca[1] - q[1] + cb[1];
          cost += dx * dx + dy * dy;
        }
        if (cost < low - 1e-9) { low = cost; best = c.slice(s).concat(c.slice(0, s)); }
      }
    });
    return best;
  }
  function samplePath(d, n, closed) {
    n = Math.max(8, n || 64);
    var p = document.createElementNS(NS, 'path');
    p.setAttribute('d', d);
    var len = 0; try { len = p.getTotalLength(); } catch (e) { len = 0; }
    var pts = [];
    for (var i = 0; i < n; i++) {
      var pt = len > 0 ? p.getPointAtLength((i / (closed ? n : n - 1)) * len) : { x: 0, y: 0 };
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
      var close = /[Zz]\s*${'$'}/.test(fromD) || /[Zz]\s*${'$'}/.test(toD);
      var both = /[Zz]\s*${'$'}/.test(fromD) && /[Zz]\s*${'$'}/.test(toD);
      var a = samplePath(fromD, samples || 64, both), b = alignPts(a, samplePath(toD, samples || 64, both), both);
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

  var TAU = Math.PI * 2, N_VEC = 72;
  var cl = function (v) { return v < 0 ? 0 : v > 1 ? 1 : v; };
  var lerp = function (a, b, p) { return a + (b - a) * p; };
  var inout = function (p) { return p < .5 ? 4 * p * p * p : 1 - Math.pow(-2 * p + 2, 3) / 2; };
  var springProgress = function (p) { return p <= 0 ? 0 : p >= 1 ? 1 : 1 - Math.exp(-6.5 * p) * Math.cos(10 * p) * (1 - p); };
  var G_ALPHABET = {
    A: "06 02 10 30 42 46|04 44", B: "06 00 30 41 42 33 03|33 44 45 36 06", C: "41 30 10 01 05 16 36 45",
    D: "06 00 20 42 44 26 06", E: "40 00 06 46|03 33", F: "40 00 06|03 33", G: "41 30 10 01 05 16 36 45 43 23",
    H: "00 06|40 46|03 43", I: "10 30|20 26|16 36", J: "40 45 36 16 05", K: "00 06|40 03 46", L: "00 06 46",
    M: "06 00 23 40 46", N: "06 00 46 40", O: "10 30 41 45 36 16 05 01 10", P: "06 00 30 41 42 33 03",
    Q: "10 30 41 45 36 16 05 01 10|24 46", R: "06 00 30 41 42 33 03|23 46", S: "41 30 10 01 02 13 33 44 45 36 16 05",
    T: "00 40|20 26", U: "00 05 16 36 45 40", V: "00 26 40", W: "00 16 23 36 40", X: "00 46|40 06",
    Y: "00 23 40|23 26", Z: "00 40 06 46", 0: "10 30 41 45 36 16 05 01 10", 1: "11 20 26|16 36",
    2: "01 10 30 41 42 06 46", 3: "00 40 22 33 44 45 36 16 05", 4: "36 30 04 44", 5: "40 00 02 32 43 45 36 06",
    6: "30 12 04 05 16 36 45 44 33 04", 7: "00 40 16", 8: "10 30 41 42 33 13 02 01 10|13 04 05 16 36 45 44 33",
    9: "43 13 02 01 10 30 41 42 34 16", "!": "20 24|26 26", "?": "01 10 30 41 42 23 24|26 26"
  };
  var polyLen = function (c) { var l = 0; for (var i = 1; i < c.length; i++) l += Math.hypot(c[i][0] - c[i-1][0], c[i][1] - c[i-1][1]); return l; };
  function resample(c, n) {
    n = n || N_VEC; var total = polyLen(c), out = []; var i = 1, done = 0;
    for (var k = 0; k < n; k++) {
      var d = total * k / (n - 1), s = 0;
      while (i < c.length - 1 && done + (s = Math.hypot(c[i][0] - c[i-1][0], c[i][1] - c[i-1][1])) < d) { done += s; i++; }
      var a = c[i-1], b = c[i] || a; s = Math.hypot(b[0] - a[0], b[1] - a[1]);
      var q = s ? cl((d - done) / s) : 0;
      out.push([lerp(a[0], b[0], q), lerp(a[1], b[1], q)]);
    }
    return out;
  }
  function round(c) {
    for (var r = 0; r < 2; r++) {
      if (c.length < 3) return c;
      var o = [c[0]];
      for (var i = 0; i < c.length - 1; i++) {
        var a = c[i], b = c[i+1];
        o.push([lerp(a[0], b[0], .22), lerp(a[1], b[1], .22)], [lerp(a[0], b[0], .78), lerp(a[1], b[1], .78)]);
      }
      o.push(c[c.length - 1]); c = o;
    }
    return c;
  }
  function polar(f, n) {
    n = n || 240; var pts = [];
    for (var i = 0; i <= n; i++) {
      var a = i / n * TAU - TAU / 4, r = f(a, i % n);
      pts.push([Math.cos(a) * r, Math.sin(a) * r]);
    }
    return [pts];
  }
  var shapes = {
    circle: function () { return polar(function () { return 300; }); },
    flower: function (opts) { var petals = (opts && opts.petals) || 7; return polar(function (a) { return 230 + 105 * Math.pow(Math.abs(Math.sin((a + TAU / 4) * petals / 2)), .6); }); },
    star: function (opts) { var pts = (opts && opts.points) || 5; return polar(function (a) { var u = ((a + TAU / 4) / TAU * pts) % 1, v = Math.abs(u * 2 - 1); return 150 + 210 * Math.pow(v, 1.7); }); },
    squircle: function () { return polar(function (a) { return 290 / Math.pow(Math.pow(Math.abs(Math.cos(a)), 4) + Math.pow(Math.abs(Math.sin(a)), 4), .25); }); },
    heart: function () {
      var pts = [];
      for (var i = 0; i <= 240; i++) {
        var a = i / 240 * TAU;
        pts.push([304 * Math.pow(Math.sin(a), 3), -19 * (13 * Math.cos(a) - 5 * Math.cos(2 * a) - 2 * Math.cos(3 * a) - Math.cos(4 * a)) - 30]);
      }
      return [pts];
    },
    spiral: function () {
      var pts = [];
      for (var i = 0; i <= 399; i++) {
        var u = i / 399, a = u * TAU * 3.5;
        pts.push([Math.cos(a) * (20 + 320 * u), Math.sin(a) * (20 + 320 * u)]);
      }
      return [pts];
    }
  };
  function word(text) {
    var lines = String(text).toUpperCase().split("\n"), out = [];
    var maxW = 4; lines.forEach(function (l) { var w = l.length * 6 - 2; if (w > maxW) maxW = w; });
    var s = Math.min(760 / maxW, 34);
    lines.forEach(function (line, row) {
      var x0 = -(line.length * 6 - 2) * s / 2, y0 = (row - (lines.length - 1) / 2) * s * 9 - 3 * s;
      Array.from(line).forEach(function (ch, i) {
        if (G_ALPHABET[ch]) G_ALPHABET[ch].split("|").forEach(function (st) {
          out.push(round(st.split(" ").map(function (p) { return [x0 + (i * 6 + +p[0]) * s, y0 + +p[1] * s]; })));
        });
      });
    });
    return { c: out.length ? out : shapes.circle(), w: Math.min(s * 1.25, 38), fill: 0 };
  }
  function path(d) {
    var raw = d.split(/(?=M)/).filter(Boolean).map(function (part) {
      var e = document.createElementNS(NS, "path"); e.setAttribute("d", part);
      var L = 0; try { L = e.getTotalLength(); } catch (err) { L = 0; }
      var pts = [];
      for (var i = 0; i < 200; i++) { var pt = e.getPointAtLength(L * i / 199); pts.push([pt.x, pt.y]); }
      return pts;
    });
    var all = [].concat.apply([], raw), X = all.map(function (p) { return p[0]; }), Y = all.map(function (p) { return p[1]; });
    var a = Math.min.apply(null, X), b = Math.max.apply(null, X), c = Math.min.apply(null, Y), e = Math.max.apply(null, Y);
    var k = 620 / Math.max(b - a, e - c, 1);
    return {
      c: raw.map(function (r) { return r.map(function (pt) { return [(pt[0] - (a + b) / 2) * k, (pt[1] - (c + e) / 2) * k]; }); }),
      w: 14, fill: 1
    };
  }
  function splitStrokes(cs, n) {
    cs = cs.slice();
    while (cs.length < n) {
      var j = 0; cs.forEach(function (c, i) { if (polyLen(c) > polyLen(cs[j])) j = i; });
      var r = resample(cs[j], N_VEC * 2);
      cs.splice(j, 1, r.slice(0, N_VEC), r.slice(N_VEC - 1));
    }
    return cs.map(function (c) { return resample(c); });
  }
  function pairForms(a, b) {
    var n = Math.max(a.c.length, b.c.length), A = splitStrokes(a.c, n), B = splitStrokes(b.c, n);
    return A.map(function (p, i) {
      var q = B[i], loop = Math.hypot(q[0][0] - q[N_VEC - 1][0], q[0][1] - q[N_VEC - 1][1]) < 2;
      var best = q, score = Infinity;
      [q, q.slice().reverse()].forEach(function (dir) {
        for (var o = 0; o < (loop ? N_VEC - 1 : 1); o += (loop ? 3 : 1)) {
          var r = o ? dir.slice(o, N_VEC - 1).concat(dir.slice(0, o + 1)) : dir;
          var s = 0; for (var k = 0; k < N_VEC; k += 6) s += Math.pow(p[k][0] - r[k][0], 2) + Math.pow(p[k][1] - r[k][1], 2);
          if (s < score) { score = s; best = r; }
        }
      });
      return [p, best];
    });
  }
  function hexLerp(a, b, p) {
    return "#" + [1, 3, 5].map(function (i) {
      return Math.round(lerp(parseInt(a.slice(i, i + 2), 16), parseInt(b.slice(i, i + 2), 16), p)).toString(16).padStart(2, "0");
    }).join("");
  }
  function createMotion(cv, beats) {
    var x = cv.getContext("2d"), B = [], dur = 0, t = 0, last = 0, raf = 0, playing = true, finger = null;
    function resolveForm(b) {
      if (b.word != null) return word(b.word);
      if (b.path) return path(b.path);
      var fn = shapes[b.shape || "circle"] || shapes.circle;
      return { c: fn(b), w: b.shape === "spiral" ? 30 : 14, fill: b.shape === "spiral" ? 0 : 1, sector: true };
    }
    function load(list) {
      B = list.map(function (b) { return Object.assign({ hold: 1.5, morph: 1.1, color: "#ffffff", bg: "#1f2a8a" }, b, { f: resolveForm(b) }); });
      B.forEach(function (b, i) {
        var prev = B[(i || B.length) - 1];
        b.pairs = pairForms(prev.f, b.f);
        b.prev = prev;
      });
      dur = 0; B.forEach(function (b) { b.at = dur; dur += b.morph + b.hold; }); t = 0;
    }
    function geo(b, u) {
      var m = b.morph, n = b.pairs.length;
      return b.pairs.map(function (pair, s) {
        var p0 = pair[0], z = pair[1];
        return p0.map(function (p, k) {
          var lag = (s / n) * .22 + (k / N_VEC) * .23, q = cl((u / m - lag) / .55), e = springProgress(q);
          var dx = z[k][0] - p[0], dy = z[k][1] - p[1], arc = Math.sin(Math.PI * inout(q)) * (s % 2 ? .28 : -.28);
          return [p[0] + dx * e - dy * arc, p[1] + dy * e + dx * arc];
        });
      });
    }
    function trace(g) {
      x.beginPath();
      g.forEach(function (c) {
        x.moveTo(c[0][0], c[0][1]);
        for (var k = 1; k < c.length; k++) x.lineTo(c[k][0], c[k][1]);
      });
    }
    function frame(time) {
      if (!B.length) return;
      t = ((time % dur) + dur) % dur;
      var b = B[0]; for (var i = B.length - 1; i >= 0; i--) { if (B[i].at <= t) { b = B[i]; break; } }
      var u = t - b.at, p = cl(u / b.morph), a = b.prev, W = cv.width, H = cv.height, S = Math.min(W, H * .8) / 900;
      x.setTransform(1, 0, 0, 1, 0, 0); x.fillStyle = a.bg; x.fillRect(0, 0, W, H); x.translate(W / 2, H / 2);
      var iris = inout(cl(p * 1.35));
      if (iris > 0) {
        var R = Math.hypot(W, H) * .82 * iris, turn = (1 - iris) * 2.4;
        x.fillStyle = b.bg; x.beginPath();
        for (var i = 0; i <= 120; i++) {
          var gAng = i / 120 * TAU, r = R * (1 + .17 * (1 - iris) * Math.sin(gAng * 6));
          x[i ? "lineTo" : "moveTo"](Math.cos(gAng + turn) * r, Math.sin(gAng + turn) * r);
        }
        x.fill();
      }
      var punch = 1 + .07 * Math.sin(Math.PI * p) + .018 * Math.max(0, u - b.morph);
      x.scale(S * punch, S * punch); x.rotate(Math.sin(Math.PI * p) * (B.indexOf(b) % 2 ? .07 : -.07));
      x.lineCap = x.lineJoin = "round";
      var col = hexLerp(a.color, b.color, inout(p)), w = lerp(a.f.w, b.f.w, inout(p)), fill = lerp(a.f.fill, b.f.fill, b.f.fill > a.f.fill ? Math.pow(p, 3) : cl(p * 5));
      var G0 = geo(b, u);
      if (finger) {
        var fx = (finger[0] - W / 2) / (S * punch), fy = (finger[1] - H / 2) / (S * punch);
        G0.forEach(function (c) {
          c.forEach(function (q) {
            var dx = q[0] - fx, dy = q[1] - fy, d = Math.hypot(dx, dy) || 1, f = Math.pow(cl(1 - d / 220), 2) * 120;
            q[0] += dx / d * f; q[1] += dy / d * f;
          });
        });
      }
      var land = u - b.morph * .7;
      if (land > 0 && land < 1.4) {
        x.strokeStyle = col;
        for (var i = 0; i < 3; i++) {
          var r = cl(land / 1.4 - i * .12); if (!r) continue;
          x.globalAlpha = (1 - r) * .5; x.lineWidth = 10 * (1 - r);
          x.beginPath(); x.arc(0, 0, 320 + 420 * (1 - Math.pow(1 - r, 3)), 0, TAU); x.stroke();
        }
      }
      var trail = b.echo || [b.bg === "#ffd166" ? "#ff5a47" : "#ffd166", "#ff5a47", "#8ee3c2"];
      for (var i = trail.length; i >= 1; i--) {
        var gTrail = geo(b, u - i * .055);
        x.globalAlpha = cl(Math.sin(Math.PI * cl(u / (b.morph + .4))) * 1.4);
        x.strokeStyle = trail[i - 1]; x.lineWidth = w * (1 - i * .16); trace(gTrail); x.stroke();
      }
      x.globalAlpha = 1;
      if (fill > .01) {
        var fan = (b.f.fill >= a.f.fill ? b : a).f.sector;
        x.beginPath();
        G0.forEach(function (c) {
          x.moveTo(c[0][0], c[0][1]); c.forEach(function (q) { x.lineTo(q[0], q[1]); }); if (fan) x.lineTo(0, 0);
        });
        x.globalAlpha = fill; x.fillStyle = col; x.fill(fan ? "nonzero" : "evenodd"); x.globalAlpha = 1;
      }
      trace(G0); x.strokeStyle = col; x.lineWidth = w; x.stroke();
      var run = cl((u - b.morph) * 3) * cl((b.morph + b.hold - u) * 4);
      if (run > 0) {
        x.fillStyle = trail[0];
        G0.forEach(function (c, i) {
          var q = c[Math.floor(((u * .45 + i * .137) % 1) * (N_VEC - 1))];
          x.beginPath(); x.arc(q[0], q[1], w * .42 * run, 0, TAU); x.fill();
        });
      }
      x.fillStyle = col;
      for (var i = 0; i < 14; i++) {
        var gAng = i * 2.4 + t * (.12 + (i % 3) * .05) + inout(p) * 1.6, r = 430 + (i % 4) * 55 + 90 * Math.sin(Math.PI * p);
        x.save(); x.translate(Math.cos(gAng) * r, Math.sin(gAng) * r); x.rotate(gAng * 3); x.globalAlpha = .55;
        x.beginPath(); x.ellipse(0, 0, 8 + (i % 3) * 7, 4 + (i % 2) * 3, 0, 0, TAU); x.fill(); x.restore();
      }
      x.globalAlpha = 1;
    }
    function tick(now) {
      raf = requestAnimationFrame(tick);
      var dt = last ? Math.min((now - last) / 1000, .05) : 0; last = now;
      var r = cv.getBoundingClientRect(), d = Math.min(window.devicePixelRatio || 1, 2), w = Math.round(r.width * d), h = Math.round(r.height * d);
      if (w !== cv.width || h !== cv.height) { cv.width = w; cv.height = h; }
      frame(t + (playing ? dt : 0));
    }
    function point(e) {
      var r = cv.getBoundingClientRect(), d = cv.width / (r.width || 1);
      finger = [(e.clientX - r.left) * d, (e.clientY - r.top) * d];
    }
    cv.addEventListener("pointerdown", point);
    cv.addEventListener("pointermove", function (e) { if (finger) point(e); });
    ["pointerup", "pointercancel", "pointerleave"].forEach(function (n) { cv.addEventListener(n, function () { finger = null; }); });
    load(beats || []); raf = requestAnimationFrame(tick);
    return {
      load: load, seek: frame,
      play: function () { playing = true; }, pause: function () { playing = false; },
      toggle: function () { playing = !playing; return playing; },
      next: function () { var n = B.find(function (b) { return b.at > t + .01; }); t = n ? n.at : 0; playing = true; },
      get time() { return t; }, get duration() { return dur; }, get playing() { return playing; },
      destroy: function () { cancelAnimationFrame(raf); }
    };
  }
  Object.assign(aio.vector, {
    springProgress: springProgress,
    shapes: shapes,
    word: word,
    path: path,
    createMotion: createMotion
  });
  aio.museVector = aio.vector;
})(window);
"""

    private val STAGE_MOTION_JS: String = """(function (g) {
  'use strict';
  var aio = g.aio;
// Muse Motion 2 · scenes are plain JSON, frames are drawn on one canvas, no dependencies
const TAU=Math.PI*2,cl=v=>Math.min(1,Math.max(0,v)),fr=v=>v-Math.floor(v);
const rnd=n=>fr(Math.sin(n*91.7+13.1)*43758.5453);
var eases={linear:p=>p,smooth:p=>p*p*(3-2*p),out:p=>1-(1-p)**3,back:p=>1+2.7*(p-1)**3+1.7*(p-1)**2,
 elastic:p=>p===0||p===1?p:2**(-10*p)*Math.sin((p*10-.75)*TAU/3)+1,
 bounce:p=>{const n=7.5625,d=2.75;if(p<1/d)return n*p*p;if(p<2/d)return n*(p-=1.5/d)*p+.75;if(p<2.5/d)return n*(p-=2.25/d)*p+.9375;return n*(p-=2.625/d)*p+.984375}};
function mix(a,b,q){if(typeof a==='number')return a+(b-a)*q;if(Array.isArray(a)&&a.length===b.length)return a.map((v,i)=>mix(v,b[i],q));
 if(/^#[0-9a-f]{6}${"$"}/i.test(a)&&/^#[0-9a-f]{6}${"$"}/i.test(b))return'#'+[1,3,5].map(i=>Math.round(cl(mix(parseInt(a.slice(i,i+2),16),parseInt(b.slice(i,i+2),16),q)/255)*255).toString(16).padStart(2,'0')).join('');return q<.5?a:b}
// smooth curve through points, sampled once per frame
function spline(p,n){const out=[],m=p.length-1;for(let i=0;i<=n;i++){const u=i/n*m,k=Math.min(m-1,u|0),t=u-k,[a,b,c,d]=[p[k-1]||p[k],p[k],p[k+1],p[k+2]||p[k+1]];
 out.push([0,1].map(j=>.5*(2*b[j]+(c[j]-a[j])*t+(2*a[j]-5*b[j]+4*c[j]-d[j])*t*t+(3*b[j]-a[j]-3*c[j]+d[j])*t*t*t)))}return out}
function leaf(x,len,wid){x.beginPath();x.moveTo(0,0);x.bezierCurveTo(len*.3,-wid,len*.8,-wid*.7,len,0);x.bezierCurveTo(len*.7,wid*.8,len*.25,wid,0,0);x.fill()}
function ribbon(x,pts,width,prog){const n=Math.floor((pts.length-1)*prog);if(n<2)return;const L=[],R=[];
 for(let i=0;i<=n;i++){const a=pts[Math.max(0,i-1)],b=pts[Math.min(n,i+1)],dx=b[0]-a[0],dy=b[1]-a[1],d=Math.hypot(dx,dy)||1,w=width/2*Math.sin(Math.PI*(.04+.92*i/n))**.7;
  L.push([pts[i][0]-dy/d*w,pts[i][1]+dx/d*w]);R.push([pts[i][0]+dy/d*w,pts[i][1]-dx/d*w])}
 x.beginPath();L.concat(R.reverse()).forEach((p,i)=>i?x.lineTo(...p):x.moveTo(...p));x.fill()}
const sprites=new Map();
function glyph(ch,font,color){const key=ch+font+color;let s=sprites.get(key);if(s)return s;if(sprites.size>300)sprites.clear();
 const c=document.createElement('canvas'),g=c.getContext('2d');g.font=font;const size=parseFloat(font),w=g.measureText(ch).width;c.width=w+size;c.height=size*1.6;
 g.font=font;g.fillStyle=color;g.fillText(ch,size/2,size*1.15);s={c,w,size};sprites.set(key,s);return s}
var layers={
 line(x,{points,width=30,color='#ffd166',bend=0,speed=1,strands=1,gap=18},t,age,draw){x.fillStyle=color;const base=spline(points,64);
  for(let s=0;s<strands;s++){const pts=base.map(([a,b],i)=>[a,b+Math.sin(i/64*TAU*1.5-t*speed*3+s*.6)*bend*Math.sin(Math.PI*i/64)+(s-(strands-1)/2)*gap]);
   ribbon(x,pts,width/(1+s*.35),cl(draw*1.25-s*.08))}},
 text(x,{text='Muse',x:cx=500,y=300,size=120,color='#ffffff',motion='jump',height=90,rate=.8,font='Shrikhand, Georgia, serif',path,speed=.05,maxWidth},t,age,draw,env){
  let f=size + "px " + font,g=Array.from(text).map(c=>glyph(c,f,color)),total=g.reduce((n,s)=>n+s.w,0);
  const fit=Math.min(1,(maxWidth||env.w*.94)/(total||1)),pts=path&&spline(path,200),len=[0];
  if(pts)for(let i=1;i<pts.length;i++)len.push(len[i-1]+Math.hypot(pts[i][0]-pts[i-1][0],pts[i][1]-pts[i-1][1]));
  let at=-total/2;
  g.forEach((s,i)=>{let dy=0,sy=1,rot=0,px=cx+(at+s.w/2)*fit,py=y;const e=cl(age*1.6-i*.09);at+=s.w;
   if(pts){const L=len[200],d=((fr(t*speed)*L+(at-s.w/2+total/2))%L+L)%L;let k=1;while(k<200&&len[k]<d)k++;
    const A=pts[k-1],B=pts[k],q=(d-len[k-1])/(len[k]-len[k-1]||1);px=A[0]+(B[0]-A[0])*q;py=A[1]+(B[1]-A[1])*q;rot=Math.atan2(B[1]-A[1],B[0]-A[0])}
   if(motion==='jump'){const c=fr(t*rate-i*.09);if(c<.65){const u=c/.65;dy=-4*u*(1-u)*height;sy=1+.22*Math.abs(1-2*u);rot+=(u-.5)*.18*Math.sin(Math.PI*u)}else sy=1-.3*Math.sin(Math.PI*(c-.65)/.35)}
   else if(motion==='wave'){dy=Math.sin(t*3-i*.55)*height*.35;rot+=Math.cos(t*3-i*.55)*.12}
   else if(motion==='drop')dy=-(1-eases.bounce(e))*420;
   if(env.finger){const ox=px-env.finger[0],oy=py-size*.3-env.finger[1],d=Math.hypot(ox,oy)||1,push=cl(1-d/200)**2*90;px+=ox/d*push;py+=oy/d*push;rot+=ox/d*push/160}
   if(e>0){x.save();x.globalAlpha*=cl(e*3);x.translate(px,py+dy*fit);x.rotate(rot);x.scale((2-sy)*eases.back(e)*fit,sy*eases.back(e)*fit);x.drawImage(s.c,-s.w/2-s.size/2,-s.size*1.15);x.restore()}})},
 blob(x,{x:cx=500,y=280,r=140,color='#ff5a47',wobble=.07,lobes=3,speed=1,label,ink='#ffffff',font='Shrikhand, Georgia, serif'},t,age){
  const g=eases.elastic(cl(age*.8));x.save();x.translate(cx,y);x.scale(g,g);x.fillStyle=color;x.beginPath();
  for(let i=0;i<=72;i++){const a=i/72*TAU,k=r*(1+wobble*Math.sin(a*lobes+t*2.4*speed)+wobble*.6*Math.sin(a*(lobes+2)-t*1.7*speed));x[i?'lineTo':'moveTo'](Math.cos(a)*k,Math.sin(a)*k)}x.fill();
  if(label){x.fillStyle=ink;x.font=(r * 0.36) + "px " + font;x.textAlign='center';x.textBaseline='middle';x.fillText(label,0,0,r*1.6)}x.restore()},
 vine(x,{points,color='#8ee3c2',leaves=14,size=46,width=9},t,age,draw){x.fillStyle=color;const pts=spline(points,64);ribbon(x,pts,width,draw);
  for(let i=1;i<=leaves;i++){const u=i/(leaves+1),g=eases.back(cl((draw-u)*6));if(g<=0)continue;const k=Math.round(u*64),a=pts[k-1],b=pts[k];
   x.save();x.translate(...b);x.rotate(Math.atan2(b[1]-a[1],b[0]-a[0])+(i%2?1:-1)*(.9+Math.sin(t*2+i)*.18));x.scale(g,g);leaf(x,size*(.6+rnd(i)*.7),size*.32);x.restore()}},
 flower(x,{x:cx=500,y=280,size=110,petals=9,color='#ff5a47',center='#ffd166',spin=.15},t,age){
  for(let ring=0;ring<2;ring++){x.fillStyle=ring?center:color;for(let i=0;i<petals;i++){const g=eases.elastic(cl(age*.7-i*.04-ring*.3));x.save();x.translate(cx,y);x.rotate(i/petals*TAU+ring*.35+t*spin*(ring?-1:1));const k=g*(ring?.48:1)*(1+Math.sin(t*2+i)*.04);leaf(x,size*k,size*.34*k);x.restore()}}},
 burst(x,{x:cx=500,y=280,count=34,radius=240,colors=['#ffd166','#ff5a47','#8ee3c2','#ffffff'],every=2.4},t,age){const p=fr(age/every),e=eases.out(p);
  for(let i=0;i<count;i++){const a=rnd(i)*TAU,r=radius*(.35+rnd(i+50)*.65)*e;x.save();x.translate(cx+Math.cos(a)*r,y+Math.sin(a)*r+p*p*130);x.rotate(a+p*6*(rnd(i+9)-.5));x.scale(1-p*p,(1-p*p)*Math.cos(p*9+i));x.fillStyle=colors[i%colors.length];leaf(x,14+rnd(i+3)*26,9);x.restore()}},
 wipe(x,{color='#ff5a47',length=1.4},t,age,draw,env){const p=age/length;if(p>1)return;x.fillStyle=color;
  for(let i=0;i<Math.ceil(env.h/100)+1;i++){const a=eases.smooth(cl(p*2.4-i*.04)),b=eases.smooth(cl(p*2.4-1.2-i*.04));if(a<=b)continue;const y=i*100+30,pts=[];
   for(let k=0;k<=20;k++){const u=b+(a-b)*k/20;pts.push([-200+u*(env.w+400),y+Math.sin(u*5+i)*30])}ribbon(x,pts,170,1)}}};
const NEEDS_POINTS=['line','vine'],META=['at','dur','ease'];
/** Returns a list of readable problems. Empty list means the scene will load. */
function validate(scene){const out=[],ids=new Set();
 if(!scene||!Array.isArray(scene.layers??[]))return['layers must be an array'];
 if(scene.size&&!(scene.size[0]>0&&scene.size[1]>0))out.push('size must be [width, height]');
 (scene.layers||[]).forEach((l,i)=>{const at="layers[" + i + "]";
  if(!Object.hasOwn(layers,l?.type))return out.push(at + ': unknown type "' + (l && l.type) + '", use ' + Object.keys(layers).join(", "));
  if(NEEDS_POINTS.includes(l.type)&&!(l.points?.length>1))out.push(at + ": " + (l && l.type) + " needs 2+ points");
  if(l.id!=null){if(ids.has(l.id))out.push(at + ': duplicate id "' + (l && l.id) + '"');ids.add(l.id)}});
 return out}
// where a finger can hit a layer: [centre x, centre y, half width, half height]
function box(p){if(p.points){const X=p.points.map(q=>q[0]),Y=p.points.map(q=>q[1]),a=Math.min(...X),b=Math.max(...X),c=Math.min(...Y),d=Math.max(...Y);return[(a+b)/2,(c+d)/2,(b-a)/2+30,(d-c)/2+30]}
 if(p.type==='blob')return[p.x??500,p.y??280,p.r??140,p.r??140];
 if(p.type==='flower')return[p.x??500,p.y??280,p.size??110,p.size??110];
 if(p.type==='text'&&!p.path){const s=p.size??120;return[p.x??500,(p.y??300)-s*.35,s*(p.text??'Muse').length*.3,s*.6]}
 return null}
function createStage(el,scene={}){
 const cv=document.createElement('canvas'),x=cv.getContext('2d',{alpha:false});el.append(cv);
 let data,W,H,t=0,raf=0,last=0,visible=true,k=1,cost=0,ids=0,finger=null,recording=false;
 const still=matchMedia('(prefers-reduced-motion: reduce)').matches;let playing=!still;
 const taps=new Map(),subs=new Set();
 function props(l){let p={...l};for(const key of l.keys||[]){const q=(t-key.at)/(key.dur||1);if(q<=0)continue;const e=(eases[key.ease]||eases.smooth)(cl(q));
   for(const n in key)if(!META.includes(n))p[n]=p[n]===undefined?key[n]:mix(p[n],key[n],e)}return p}
 const alive=l=>{const age=t-(l.at||0);return age>=0&&!(l.dur&&age>l.dur)&&!(l.gone&&t>l.gone)};
 function draw(){const t0=performance.now();x.setTransform(k,0,0,k,0,0);
  const bgKeys=props({background:data.background,keys:data.bgKeys});x.fillStyle=bgKeys.background;x.fillRect(0,0,W,H);
  for(const l of data.layers){if(!alive(l))continue;const age=t-(l.at||0),p=props(l),b=box(p),hit=taps.get(l.id);x.save();
   const leaving=l.gone?cl((l.gone-t)/.35):1;x.globalAlpha=cl((p.opacity??1)*leaving);
   if(b&&(hit!=null||leaving<1)){const a=t-hit,q=a>=0&&a<1.2?.32*Math.exp(-4.5*a)*Math.sin(17*a):0,s=.6+.4*leaving;x.translate(b[0],b[1]+b[3]);x.scale((1+q)*s,(1-q)*s);x.translate(-b[0],-b[1]-b[3])}
   layers[p.type](x,p,t,age,eases.smooth(cl(age/(p.drawTime||1.6))),{w:W,h:H,finger});x.restore()}
  cost=cost*.9+(performance.now()-t0)*.1}
 const run=()=>{if(!raf&&playing&&(visible||recording))raf=requestAnimationFrame(tick)};
 function tick(now){raf=0;t+=last?Math.min((now-last)/1000,.05):0;last=now;if(data.loop&&t>data.loop)t=0;
  if(data.layers.some(l=>l.gone&&t>l.gone))data.layers=data.layers.filter(l=>!(l.gone&&t>l.gone));draw();run()}
 const halt=()=>{cancelAnimationFrame(raf);raf=0;last=0};
 const own=(l,used)=>{let id=l.id;if(id==null)do id='layer'+ ++ids;while(used.has(id));used.add(id);return{...structuredClone(l),id}};
 const assert=s=>{const e=validate(s);if(e.length)throw Error(e.join('; '))};
 const find=id=>{const l=data.layers.find(l=>l.id===id&&!l.gone);if(!l)throw Error('no layer '+id);return l};
 // when not playing, show the finished picture instead of the empty first frame
 const settle=()=>{if(!playing)t=Math.max(t,...data.layers.filter(l=>l.type!=='wipe').map(l=>(l.at||0)+3),3);draw()};
 const tween=(l,values,dur,ease)=>{if(playing){(l.keys||=[]).push({...values,at:t,dur,ease});
   if(l.keys.length>40){const old=l.keys.shift();for(const n in old)if(!META.includes(n))l[n]=old[n]}}else{delete l.keys;Object.assign(l,values)}};
 const api={canvas:cv,
  load(s){assert(s);const used=new Set((s.layers||[]).map(l=>l.id).filter(v=>v!=null));
   data={background:s.background||'#1f2a8a',loop:s.loop||0,size:s.size||[1000,560],layers:(s.layers||[]).map(l=>own(l,used))};t=0;taps.clear();size();settle();run();return api},
  /** Morph to another scene. Same id and type: it travels. New id: it enters. Missing id: it leaves. */
  to(s,dur=.9,ease='back'){assert(s);if(!playing)return api.load(s);
   const next=s.layers||[],used=new Set([...data.layers,...next].map(l=>l.id).filter(v=>v!=null)),kept=new Set(),out=[];
   for(const n of next){const old=data.layers.find(l=>!l.gone&&l.id===n.id&&l.type===n.type);
    if(old){const{id,type,at,dur:_,keys,...v}=n,now=props(old);for(const key in now)if(!(key in old))old[key]=now[key];
     for(const key in v)old[key]??=now[key]??v[key];tween(old,v,dur,ease);delete old.dur;kept.add(old);out.push(old)}
    else out.push({...own(n,used),at:t+(n.at??dur*.35)})}
   const leaving=data.layers.filter(l=>!kept.has(l)).map(l=>({...l,gone:l.gone??t+.35}));
   if(s.background&&s.background!==data.background)(data.bgKeys||=[]).push({background:s.background,at:t,dur,ease:'smooth'});
   data.layers=[...leaving,...out];draw();run();return api},
  add(l){assert({layers:[l]});const n=own(l,new Set(data.layers.map(v=>v.id)));n.at??=t;data.layers.push(n);settle();return n.id},
  get(id){return props(find(id))},
  set(id,values,dur=.6,ease='smooth'){tween(find(id),values,dur,ease);draw();return api},
  remove(id){const l=find(id);if(playing)l.gone=t+.35;else data.layers.splice(data.layers.indexOf(l),1);draw();return api},
  squish(id){find(id);taps.set(id,t);run();return api},
  /** on(fn) is called with {id, x, y} on every tap. Returns an unsubscribe function. */
  on(fn){subs.add(fn);return()=>subs.delete(fn)},
  play(){playing=true;run();return api},pause(){playing=false;halt();return api},seek(s){t=s;draw();return api},
  /** Records the live canvas, touches included. Resolves to a video Blob. */
  record(seconds=4,fps=60){if(recording)return Promise.reject(Error('already recording'));
   if(!window.MediaRecorder||!cv.captureStream)return Promise.reject(Error('video recording is not supported here'));
   const type=['video/mp4;codecs=avc1','video/webm;codecs=vp9','video/webm'].find(m=>MediaRecorder.isTypeSupported(m));
   const stream=cv.captureStream(fps),rec=new MediaRecorder(stream,{mimeType:type,videoBitsPerSecond:8e6}),parts=[],was=playing;recording=true;
   return new Promise((res,rej)=>{rec.ondataavailable=e=>parts.push(e.data);rec.onerror=e=>rej(e.error);
    rec.onstop=()=>{stream.getTracks().forEach(v=>v.stop());recording=false;if(!was)api.pause();res(new Blob(parts,{type:rec.mimeType}))};
    rec.start();api.play();setTimeout(()=>rec.stop(),seconds*1000)})},
  toJSON:()=>{const{bgKeys,...d}=data,o=structuredClone({...d,layers:d.layers.filter(l=>!l.gone)});if(bgKeys)o.background=bgKeys.at(-1).background;
   o.layers=o.layers.map(({keys,at,...l})=>{for(const key of keys||[])for(const n in key)if(!META.includes(n))l[n]=key[n];return l});return o},
  stats:()=>({msPerFrame:+cost.toFixed(2),layers:data.layers.length}),
  destroy(){halt();io.disconnect();ro.disconnect();subs.clear();cv.remove()}};
 function size(){[W,H]=data.size;cv.style.cssText="display:block;width:100%;aspect-ratio:" + W + "/" + H + ";touch-action:pan-y";
  const c=Math.round((el.clientWidth||600)*Math.min(devicePixelRatio||1,2));k=c/W;cv.width=c;cv.height=Math.round(H*k)}
 const point=e=>{const r=cv.getBoundingClientRect();return[(e.clientX-r.left)/r.width*W,(e.clientY-r.top)/r.height*H]};
 cv.addEventListener('pointerdown',e=>{const[px,py]=point(e);finger=[px,py];let id=null;
  for(let i=data.layers.length-1;i>=0;i--){const l=data.layers[i];if(!alive(l)||l.gone)continue;const b=box(props(l));if(b&&Math.abs(px-b[0])<b[2]&&Math.abs(py-b[1])<b[3]){id=l.id;break}}
  if(id!=null)taps.set(id,t);subs.forEach(f=>f({id,x:px,y:py}));draw()});
 cv.addEventListener('pointermove',e=>{finger=point(e)});
 for(const n of['pointerup','pointercancel','pointerleave'])cv.addEventListener(n,()=>{finger=null});
 api.load(scene);
 const ro=new ResizeObserver(()=>{size();draw()});ro.observe(el);
 const io=new IntersectionObserver(([e])=>{visible=e.isIntersecting;visible?run():halt()});io.observe(cv);
 document.fonts?.ready.then(()=>{sprites.clear();draw()});return api}

  aio.motionStage = {
    eases: eases,
    layers: layers,
    validate: validate,
    createStage: createStage
  };
  aio.museMotion = aio.motionStage;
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
        "motion_stage" to STAGE_MOTION_JS,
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
        "vector" to Regex("aio\\.(?:vector|museVector)\\b"),
        "motion_stage" to Regex("aio\\.(?:motionStage|museMotion|createStage)\\b"),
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
    val PROMPT: String = "AIO KIT v3.0 (v${com.example.BuildConfig.VERSION_NAME}, offline, auto-loaded on use; prefer over boilerplate): " +
        "aio.store(key, initial) persistent state; " +
        "aio.toast/dialog/confirm/prompt (Promises, never alert/confirm/prompt); " +
        "aio.sfx.play('click|pop|success|error|coin|whoosh|level|hit') + parametric aio.sfx.fx({freq,slide,dur,wave,noise,combo,pitchVar}) + aio.haptic('light|medium|heavy|success|error'); " +
        "aio.juice (hitstop, isFrozen, shake(el), offset(mag), pop(el), flash(color,ms), burst(x,y,n,opts), floatText(x,y,txt,opts), stepAndDraw(ctx,dt)); " +
        "aio.timeline([{at,dur,ease,onUpdate,onStart}],{loop,onDone}) for motion choreography, intros & style shifts; " +
        "aio.vector (drawPath(el,ms,opts), morph(fromD,toD,samples), animateMorph(el,fromD,toD,ms), spring({stiffness,damping}), rig(joints) with sway) for 100% offline vector rigs & SVG morphing; " +
        "Muse Motion 3.0 (offline, zero-import `window.Muse` — NO `<script src>`/CDN/imports; use for living-ink graphic posters, kinetic type, geometric SVG morphs & cel solids; for custom narrative/character/physics/camera animations, use pure HTML5 `<canvas>` 2D + `requestAnimationFrame` with `<!-- @kind motion -->` and `aio:motion-play`/`pause`/`restart` listeners instead!): " +
            "doc={size,seed,seamless,scenes:[{duration,bg,transition,transitionTime,layers}]}; " +
            "layer source (EXACTLY ONE of text [lowercase,stretch,tall,slant,sharp], shape [circle|flower|star|spike|squircle|blob|heart|bolt|eye|spiral|sigil|super|lines], path [SVG d], image [loadImage + warp|lines|halftone + warpGL], solid [torus|knot|sphere|ribbon|wave|vase + style:'cel'|'wire'|'dots', shade, ink, turn, spin3d, depth]); " +
            "choreography: morph matching id across scenes, keys:[{at,x,y,scale,rotate,opacity,color,width,ease}], along+alongTime+orient, enter(draw|slam|burst|none), exit(fade|shrink|drop|undraw|none), brushes(solid|ink|sketch|dots), fills(flat|halftone|hatch|cross|scribble|echo), misprint, fx([['name',{opts}]] for boil|squish|bend|wave|twist|glitch|explode|spin|trim|pulse), transitions(cut|diagonal|blinds|checker|flood|tear|slices|shutter); " +
            "Muse.validate(doc), Muse.createPlayer(el,doc,{touch:'push'|'pinch'|'swirl',autoplay,loop,onScene,onEnd,onError,assets}) with play/pause/seek/next/svg()/record(); direct(words,{seed,size,hold}), seedBlock(doc), defineSeed(name,choices), seedOptions, swatches, compile(doc).frame(t), drawCanvas(ctx,frame), toSVG(frame); " +
        "aio.spatial (init, setRoom('smallroom|corridor|cavern|metal'), setListener, createSource -> setPos/setOcclusion(0..1)/playTone, heartbeat(bpm,intensity), drone(fear01)) for HRTF 3D horror audio; " +
        "aio.stage3d (createHybridCamera(THREE,w,h) for smooth ortho<->persp matrix transitions, hd2dSprite(THREE,tex,opts), horrorRig(THREE,scene) with FogExp2 + flickering spot + flashlight); " +
        "aio.net (createRoom, joinRoom, send, on, players, leave, mode) for honest room-code multiplayer bridged to Kotlin AIONativeLib / BroadcastChannel / solo-bot; " +
        "Declarative HTML hooks: data-aio-sfx, data-aio-haptic, data-aio-juice='pop|shake|flash', data-aio-share, data-aio-action; " +
        "aio.tween, aio.countUp, aio.reveal, aio.squish, aio.charts.line|bar|donut, aio.router, aio.swipe, aio.h, aio.palette(n). " +
        "Header directives: @kind, @title, @subtitle, @orientation landscape|portrait|auto, @aspect 16:9|9:16|auto, @fps 60, @multiplayer local|room|p2p|colyseus|off, @target web|itch|crazygames|poki|android, @palette #accent [#accent2] dark|light warm|cool|neutral, @use vector,spatial,stage3d,juice,timeline,net,sfx,three (ONLY bundled offline engines: Canvas2D, SVG, window.Muse, Three.js — never invent engines or ask users to copy HTML), @theme, @font. " +
        "Optional <native lang=\"kotlin|java\" file=\"GameHook.kt\"> blocks export straight into the generated Android/Kotlin/Java library."
}
