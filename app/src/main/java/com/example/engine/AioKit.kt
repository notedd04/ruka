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
    o.type = type || 'sine'; o.frequency.setValueAtTime(freq, t); if (slideTo) o.frequency.exponentialRampToValueAtTime(slideTo, t + dur);
    gn.gain.setValueAtTime(0.0001, t); gn.gain.exponentialRampToValueAtTime(vol || 0.2, t + 0.012); gn.gain.exponentialRampToValueAtTime(0.0001, t + dur);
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
  /** aio.sfx.play('pop'). Names: click pop success error coin whoosh level hit. Works offline (synthesised). */
  aio.sfx = {
    play: function (name) { if (muted) return; var f = LIB[name]; if (f) { try { f(); } catch (e) { } } },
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

    /** Module name -> source, in injection order (core is added automatically). */
    val MODULES: Map<String, String> = linkedMapOf(
        "store" to STORE_JS,
        "ui" to UI_JS,
        "sfx" to SFX_JS,
        "motion" to MOTION_JS,
        "gesture" to GESTURE_JS,
        "dom" to DOM_JS,
        "router" to ROUTER_JS,
        "charts" to CHARTS_JS
    )

    /** Calls that pull a module in even when the author forgot `@use`. */
    private val TRIGGERS: Map<String, Regex> = mapOf(
        "store" to Regex("aio\\.store\\s*\\("),
        "ui" to Regex("aio\\.(?:toast|dialog|confirm|prompt)\\s*\\("),
        "sfx" to Regex("aio\\.(?:sfx|haptic)\\b"),
        "motion" to Regex("aio\\.(?:tween|ease|countUp|reveal|squish)\\b"),
        "gesture" to Regex("aio\\.(?:swipe|hold)\\s*\\("),
        "dom" to Regex("aio\\.(?:h|mount)\\s*\\("),
        "router" to Regex("aio\\.(?:router|go)\\s*\\("),
        "charts" to Regex("aio\\.charts\\b")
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
        if (wanted.isEmpty() && !Regex("\\baio\\.").containsMatchIn(code)) return ""
        return buildString {
            append(CORE).append('\n')
            MODULES.forEach { (name, src) -> if (name in wanted) append(src).append('\n') }
        }
    }

    /** The prompt section that teaches the model what the kit offers. */
    val PROMPT: String = "AIO KIT (offline, preloaded when you call it; prefer it over hand-rolled code): " +
        "aio.store(key, initial) persistent state with get/set/update/subscribe/reset; " +
        "aio.toast(msg,{tone:'ok'|'bad'}); aio.dialog({title,body,actions}), aio.confirm(msg), aio.prompt(title) all return Promises (never use alert/confirm/prompt); " +
        "aio.sfx.play('click|pop|success|error|coin|whoosh|level|hit') and aio.haptic('light|medium|heavy|success|error'); " +
        "aio.tween, aio.countUp(el,n), aio.reveal(selector), aio.squish(selector); " +
        "aio.charts.line|bar|donut(el,{labels,values},opts); aio.router({el,routes,start}) with aio.go(name); " +
        "aio.swipe(el,{left,right,up,down}); aio.h('div.card',{onclick},...children) builds DOM with escaped text; " +
        "aio.palette(n) returns n colours that follow your palette (use for charts, tags, categories); helpers aio.\$, aio.\$\$, aio.clamp, aio.rand, aio.pick, aio.shuffle, aio.fmt.money|number|percent|time. " +
        "Header options: @palette #accent [#accent2] dark|light warm|cool|neutral, @use store,ui,sfx (optional), @theme obsidian|paper|neon|sunset|forest|mono, @font serif|mono|rounded."
}
