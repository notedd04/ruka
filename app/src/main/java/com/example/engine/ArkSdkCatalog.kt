package com.example.engine

object ArkSdkCatalog {

    val KNOWN_EXPORTS: Map<String, Set<String>> = mapOf(
        "@aio/motion" to setOf("spring", "stepSpring", "easeOutExpo", "easeInOutCubic", "clamp", "lerp", "stagger"),
        "@aio/svg" to setOf("svgEl", "pathBuilder", "glowFilter", "ringPath"),
        "@aio/game" to setOf("createStage", "createInput", "loop", "aabb", "circleHit", "drawHud"),
        "@aio/physics" to setOf("createWorld", "addBody", "stepWorld", "applyImpulse"),
        "@aio/net" to setOf("createRoom")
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

  function createStage(canvasId, opts) {
    var w = (opts && opts.width) || 340;
    var h = (opts && opts.height) || 380;
    var canvas = document.getElementById(canvasId || 'gameCanvas');
    if (!canvas) {
      canvas = document.createElement('canvas');
      canvas.id = canvasId || 'gameCanvas';
      document.body.appendChild(canvas);
    }
    canvas.width = w;
    canvas.height = h;
    var ctx = canvas.getContext('2d');
    return { canvas: canvas, ctx: ctx, width: w, height: h };
  }
  function createInput(canvas) {
    var state = { left: false, right: false, up: false, down: false, action: false, pointerX: null, pointerY: null, active: false };
    function updatePointer(clientX, clientY) {
      if (!canvas) return;
      var rect = canvas.getBoundingClientRect();
      if (rect.width <= 0 || rect.height <= 0) return;
      state.pointerX = ((clientX - rect.left) / rect.width) * canvas.width;
      state.pointerY = ((clientY - rect.top) / rect.height) * canvas.height;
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
    window.addEventListener('keydown', function(e) {
      if (e.key === 'ArrowLeft' || e.key === 'a' || e.key === 'A') state.left = true;
      if (e.key === 'ArrowRight' || e.key === 'd' || e.key === 'D') state.right = true;
      if (e.key === 'ArrowUp' || e.key === 'w' || e.key === 'W') state.up = true;
      if (e.key === 'ArrowDown' || e.key === 's' || e.key === 'S') state.down = true;
      if (e.key === ' ' || e.key === 'Enter') state.action = true;
    });
    window.addEventListener('keyup', function(e) {
      if (e.key === 'ArrowLeft' || e.key === 'a' || e.key === 'A') state.left = false;
      if (e.key === 'ArrowRight' || e.key === 'd' || e.key === 'D') state.right = false;
      if (e.key === 'ArrowUp' || e.key === 'w' || e.key === 'W') state.up = false;
      if (e.key === 'ArrowDown' || e.key === 's' || e.key === 'S') state.down = false;
      if (e.key === ' ' || e.key === 'Enter') state.action = false;
    });
    return state;
  }
  function loop(stepFn) {
    var running = true;
    var last = performance.now();
    function frame(now) {
      if (!running) return;
      var rawDt = (now - last) / 1000;
      last = now;
      var dt = clamp(rawDt, 0.001, 0.05);
      try {
        stepFn(dt, now / 1000);
      } catch (err) {
        running = false;
        console.error('[Ark Loop] ' + (err && err.message ? err.message : String(err)));
        return;
      }
      requestAnimationFrame(frame);
    }
    requestAnimationFrame(frame);
    return { stop: function() { running = false; } };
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
    ctx.save();
    ctx.fillStyle = 'rgba(158, 197, 255, 0.92)';
    ctx.font = '600 12px -apple-system, sans-serif';
    ctx.textAlign = 'left';
    ctx.fillText(String(leftText || ''), 12, 22);
    if (rightText) {
      ctx.textAlign = 'right';
      ctx.fillText(String(rightText), ctx.canvas.width - 12, 22);
    }
    ctx.restore();
  }

  var MAX_WORLD_BODIES = 512;
  function createWorld(gravityY, maxBodies) {
    return {
      gravityY: typeof gravityY === 'number' ? gravityY : 0,
      maxBodies: Math.min(MAX_WORLD_BODIES, Math.max(1, maxBodies || MAX_WORLD_BODIES)),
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
    '@aio/game': { createStage: createStage, createInput: createInput, loop: loop, aabb: aabb, circleHit: circleHit, drawHud: drawHud },
    '@aio/physics': { createWorld: createWorld, addBody: addBody, stepWorld: stepWorld, applyImpulse: applyImpulse },
    '@aio/net': { createRoom: createRoom }
  };
  window.__aioSdk = window.__aioModules;
})();
    """

    const val ARK_TS_PROMPT_CONTRACTS: String = """
Use TypeScript inside ```ts or ```aio-ark {"kind":"game|story|app|motion","lang":"ts","title":"...","code":"..."}.
Bundled In-App @aio/* SDK Packages (do NOT invent external npm packages):
- @aio/game: createStage(canvasId?: string, opts?: {width:number;height:number}) -> {canvas, ctx, width, height}; createInput(canvas) -> {left,right,up,down,action,pointerX,pointerY,active}; loop(step: (dt: number, elapsed: number) => void); aabb(a,b); circleHit(a,b); drawHud(ctx, left, right)
- @aio/motion: spring(stiffness, damping, initial); stepSpring(state, target, dt); easeOutExpo(t); easeInOutCubic(t); clamp(v, min, max); lerp(a, b, t); stagger(index, delayMs)
- @aio/physics: createWorld(gravityY?: number, maxBodies?: number); addBody(world, {x,y,vx,vy,r,restitution}); stepWorld(world, dt, {width,height}); applyImpulse(body, ix, iy)
- @aio/svg: svgEl(tag, attrs); pathBuilder(); glowFilter(id, stdDev); ringPath(cx, cy, r, startRad, endRad)
- @aio/net: createRoom(roomId) -> {send(type, payload), onMessage(cb), close()}

Audit Rules (enforced automatically):
- Zero `as any`, `: any`, `@ts-ignore`, `@ts-nocheck`, `eval`, `new Function`, unguarded `while (true)`, or empty `catch {}`.
- Always clamp `dt` (handled inside `@aio/game` `loop`) and cap entity counts (<= 512).

Peak Example 1 (Arcade + Physics):
```ts
import { createStage, createInput, loop, circleHit, drawHud } from '@aio/game';
import { createWorld, addBody, stepWorld } from '@aio/physics';
import { spring, stepSpring, clamp } from '@aio/motion';

interface Spark { x: number; y: number; r: number; }
const { canvas, ctx, width, height } = createStage('gameCanvas', { width: 340, height: 380 });
const input = createInput(canvas);
const world = createWorld(0, 64);
const paddleX = spring(320, 26, width / 2);
let targetX: number = width / 2;
let score: number = 0;

addBody(world, { x: width / 2, y: 120, vx: 135, vy: 175, r: 8, restitution: 1.0 });

loop((dt: number) => {
  if (input.left) targetX -= 240 * dt;
  if (input.right) targetX += 240 * dt;
  if (input.pointerX !== null) targetX = input.pointerX;
  targetX = clamp(targetX, 42, width - 42);
  const px: number = stepSpring(paddleX, targetX, dt);

  stepWorld(world, dt, { width, height });
  for (const b of world.bodies) {
    if (b.y + b.r >= height - 34 && Math.abs(b.x - px) <= 44 && b.vy > 0) {
      b.vy = -Math.abs(b.vy) * 1.03;
      score += 10;
    }
  }
  ctx.fillStyle = '#070A12';
  ctx.fillRect(0, 0, width, height);
  ctx.fillStyle = '#5B9BFF';
  ctx.fillRect(px - 38, height - 34, 76, 10);
  for (const b of world.bodies) {
    ctx.beginPath(); ctx.arc(b.x, b.y, b.r, 0, Math.PI * 2); ctx.fillStyle = '#F8FAFC'; ctx.fill();
  }
  drawHud(ctx, 'SCORE ' + score, 'TS ARK');
});
```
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

const { canvas, ctx, width, height } = createStage('gameCanvas', { width: 340, height: 380 });
const input = createInput(canvas);
const world = createWorld(0, 128);
const paddleSpring = spring(360, 26, width / 2);

let targetX: number = width / 2;
let score: number = 0;
let wave: number = 1;

const ball = addBody(world, { x: width / 2, y: 230, vx: 148, vy: -185, r: 8, restitution: 1.0 });
const targets: EnergyNode[] = [];

function spawnWave(): void {
  targets.length = 0;
  const palette: string[] = ['#9EC5FF', '#5B9BFF', '#38BDF8'];
  for (let row = 0; row < 3; row++) {
    for (let col = 0; col < 5; col++) {
      targets.push({
        x: 46 + col * 62,
        y: 54 + row * 32,
        r: 11,
        alive: true,
        hue: palette[row % palette.length]
      });
    }
  }
}

spawnWave();

loop((dt: number, elapsed: number) => {
  if (input.left) targetX -= 260 * dt;
  if (input.right) targetX += 260 * dt;
  if (input.pointerX !== null) targetX = input.pointerX;
  targetX = clamp(targetX, 44, width - 44);
  const px: number = stepSpring(paddleSpring, targetX, dt);

  stepWorld(world, dt, { width, height });

  if (ball) {
    if (ball.y + ball.r >= height - 34 && ball.y - ball.r <= height - 22 &&
        Math.abs(ball.x - px) <= 44 && ball.vy > 0) {
      const offset: number = (ball.x - px) / 40;
      ball.vx = offset * (210 + wave * 12);
      ball.vy = -clamp(Math.abs(ball.vy) * 1.03, 170, 320);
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
      ball.y = 220;
      ball.vy = -Math.abs(ball.vy);
      spawnWave();
    }
  }

  ctx.fillStyle = '#070A12';
  ctx.fillRect(0, 0, width, height);

  ctx.strokeStyle = 'rgba(91, 155, 255, 0.08)';
  ctx.lineWidth = 1;
  for (let gx = 34; gx < width; gx += 34) {
    ctx.beginPath(); ctx.moveTo(gx, 0); ctx.lineTo(gx, height); ctx.stroke();
  }

  for (const node of targets) {
    if (!node.alive) continue;
    ctx.fillStyle = node.hue;
    ctx.beginPath();
    ctx.arc(node.x, node.y, node.r + Math.sin(elapsed * 4 + node.x) * 1.1, 0, Math.PI * 2);
    ctx.fill();
  }

  ctx.fillStyle = '#5B9BFF';
  ctx.beginPath();
  if (ctx.roundRect) ctx.roundRect(px - 40, height - 34, 80, 11, 6);
  else ctx.rect(px - 40, height - 34, 80, 11);
  ctx.fill();

  if (ball) {
    const glow = ctx.createRadialGradient(ball.x, ball.y, 1, ball.x, ball.y, 24);
    glow.addColorStop(0, '#FFFFFF');
    glow.addColorStop(0.5, '#5B9BFF');
    glow.addColorStop(1, 'rgba(91,155,255,0)');
    ctx.fillStyle = glow;
    ctx.beginPath();
    ctx.arc(ball.x, ball.y, 24, 0, Math.PI * 2);
    ctx.fill();
  }

  drawHud(ctx, 'SCORE ' + score, 'WAVE ' + wave + ' · TS ARK');
});
    """.trimIndent()
}
