package com.example.engine

enum class GameEngineType(val id: String, val label: String) {
    POINTSCAPE("pointscape", "PointFlow 2D→3D Surface Field"),
    CANVAS_2D("canvas_2d", "Classic 2D HTML Canvas"),
    THREE_D("three_d", "Point Cloud Surface Engine")
}

enum class GameShowcasePreset(
    val id: String,
    val title: String,
    val description: String,
    val engineType: GameEngineType,
    val htmlContent: String
) {
    POINTSCAPE_ROOM(
        id = "pointscape_room",
        title = "PointFlow: The Furnished Room",
        description = "Clipped 2D→3D surface-field room with start+momentum math layers, interactive hands, and wall proximity child points.",
        engineType = GameEngineType.POINTSCAPE,
        htmlContent = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover">
<title>PointFlow: Surface Field Room</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; user-select: none; -webkit-user-select: none; }
  html, body { width: 100%; height: 100%; overflow: hidden; background: #0d1320; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; color: #e2e8f0; touch-action: none; }
  canvas { display: block; width: 100%; height: 100%; touch-action: none; }
  #hud { position: fixed; top: 10px; left: 10px; right: 10px; display: flex; justify-content: space-between; align-items: flex-start; gap: 8px; pointer-events: none; z-index: 10; font-size: 10px; letter-spacing: 0.4px; }
  .hud-pill { background: rgba(9, 13, 24, 0.78); border: 1px solid rgba(148, 197, 255, 0.24); padding: 6px 10px; border-radius: 8px; line-height: 1.35; }
  .hud-title { color: #9ec5ff; font-weight: 700; font-size: 11px; }
  .hud-actions { display: flex; gap: 6px; pointer-events: auto; }
  .hud-btn { background: rgba(37, 99, 235, 0.9); color: #fff; border: 1px solid rgba(174, 203, 255, 0.55); padding: 7px 11px; border-radius: 999px; font-weight: 700; font-size: 10px; font-family: inherit; cursor: pointer; }
  .hud-btn.alt { background: rgba(15, 23, 42, 0.85); color: #dbeafe; border-color: rgba(148, 197, 255, 0.35); }
  .hud-btn:active { transform: scale(0.96); }
  #hint { position: fixed; bottom: 10px; left: 50%; transform: translateX(-50%); background: rgba(9, 13, 24, 0.72); border: 1px solid rgba(255, 255, 255, 0.14); padding: 5px 12px; border-radius: 999px; font-size: 9.5px; color: #cbd5e1; white-space: nowrap; pointer-events: none; z-index: 10; }
</style>
</head>
<body>
<div id="hud">
  <div class="hud-pill">
    <div class="hud-title">POINTFLOW · ROOM 001</div>
    <div id="stats">FPS 60 · MODE FIELD</div>
  </div>
  <div class="hud-actions">
    <button class="hud-btn alt" id="act-btn" type="button">LAMP (E)</button>
    <button class="hud-btn" id="lab-btn" type="button">LAB: FIELD</button>
  </div>
</div>
<div id="hint">Left drag: walk · Right drag: look · Approach walls for hands</div>
<canvas id="viewCanvas"></canvas>
<script>
(function () {
  const canvas = document.getElementById('viewCanvas');
  const ctx = canvas.getContext('2d', { alpha: false }) || canvas.getContext('2d');
  const statsEl = document.getElementById('stats');
  const labBtn = document.getElementById('lab-btn');
  const actBtn = document.getElementById('act-btn');

  // Adaptive DPR capping for locked 60 FPS on mobile WebViews
  let width = 360, height = 640, dpr = 1, dprCap = 1.5, fov = 360;
  function syncViewport(force) {
    const rect = canvas.getBoundingClientRect ? canvas.getBoundingClientRect() : { width: 0, height: 0 };
    const w = Math.max(240, Math.round(rect.width || window.innerWidth || 360));
    const h = Math.max(200, Math.round(rect.height || window.innerHeight || 640));
    const nextDpr = Math.min(window.devicePixelRatio || 1, dprCap);
    if (!force && w === width && h === height && Math.abs(nextDpr - dpr) < 0.05) return;
    width = w; height = h; dpr = nextDpr;
    canvas.width = Math.max(1, Math.floor(w * dpr));
    canvas.height = Math.max(1, Math.floor(h * dpr));
    if (ctx && ctx.setTransform) ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    fov = Math.min(w, h) * 0.92;
  }
  syncViewport(true);
  window.addEventListener('resize', function () { syncViewport(true); });
  if (typeof ResizeObserver !== 'undefined') {
    try { new ResizeObserver(function () { syncViewport(false); }).observe(canvas); } catch (_) {}
  }

  // Camera state (world units in meters, Y up, +Z forward)
  const cam = { x: 0, y: 1.58, z: -2.15, vx: 0, vz: 0, yaw: 0, pitch: -0.06, bob: 0 };
  const Z_NEAR = 0.14;
  let warmLamp = true;
  let labMode = 0; // 0 FIELD, 1 VELOCITY, 2 BIT_FLIP, 3 WIRE
  const LAB_NAMES = ['FIELD', 'VELOCITY', 'BIT_FLIP', 'WIRE'];

  // Subtle Web Audio feedback on lamp/radio interaction
  let audioCtx = null;
  function playTone(freq, dur) {
    try {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return;
      if (!audioCtx) audioCtx = new AC();
      if (audioCtx.state === 'suspended') audioCtx.resume();
      const now = audioCtx.currentTime;
      const o = audioCtx.createOscillator();
      const g = audioCtx.createGain();
      o.type = 'sine'; o.frequency.setValueAtTime(freq, now);
      g.gain.setValueAtTime(0.05, now);
      g.gain.exponentialRampToValueAtTime(0.001, now + dur);
      o.connect(g); g.connect(audioCtx.destination);
      o.start(now); o.stop(now + dur + 0.02);
    } catch (_) {}
  }

  function toggleLab() {
    labMode = (labMode + 1) % LAB_NAMES.length;
    labBtn.textContent = 'LAB: ' + LAB_NAMES[labMode];
    playTone(360 + labMode * 90, 0.09);
  }
  function toggleLamp() {
    warmLamp = !warmLamp;
    actBtn.textContent = warmLamp ? 'LAMP: WARM' : 'LAMP: COOL';
    playTone(warmLamp ? 520 : 310, 0.12);
  }
  labBtn.addEventListener('click', toggleLab);
  actBtn.addEventListener('click', toggleLamp);

  // Geometry builder (flat corner-point quads, zero textures, zero Three.js)
  const quads = [];
  const corners = [];
  const cornerMap = Object.create(null);

  function addCorner(x, y, z) {
    const k = x.toFixed(2) + ',' + y.toFixed(2) + ',' + z.toFixed(2);
    if (cornerMap[k] !== undefined) return cornerMap[k];
    const idx = corners.length / 3;
    corners.push(x, y, z);
    cornerMap[k] = idx;
    return idx;
  }

  function pushQuad(v0, v1, v2, v3, r, g, b, edgeCol, tag, nx, ny, nz) {
    addCorner(v0[0], v0[1], v0[2]);
    addCorner(v1[0], v1[1], v1[2]);
    addCorner(v2[0], v2[1], v2[2]);
    addCorner(v3[0], v3[1], v3[2]);
    quads.push({
      v: [v0, v1, v2, v3],
      r: r, g: g, b: b,
      edge: edgeCol || 'rgba(148,197,255,0.28)',
      tag: tag || 0, // 0=solid, 1=emissive, 2=floor, 3=wall, 4=accent
      n: [nx || 0, ny || 1, nz || 0]
    });
  }

  function addSubdividedQuad(p0, du, dv, su, sv, r, g, b, edgeCol, tag, n) {
    for (let iu = 0; iu < su; iu++) {
      const u0 = iu / su, u1 = (iu + 1) / su;
      for (let iv = 0; iv < sv; iv++) {
        const v0 = iv / sv, v1 = (iv + 1) / sv;
        const a = [p0[0] + du[0]*u0 + dv[0]*v0, p0[1] + du[1]*u0 + dv[1]*v0, p0[2] + du[2]*u0 + dv[2]*v0];
        const bPt = [p0[0] + du[0]*u1 + dv[0]*v0, p0[1] + du[1]*u1 + dv[1]*v0, p0[2] + du[2]*u1 + dv[2]*v0];
        const c = [p0[0] + du[0]*u1 + dv[0]*v1, p0[1] + du[1]*u1 + dv[1]*v1, p0[2] + du[2]*u1 + dv[2]*v1];
        const d = [p0[0] + du[0]*u0 + dv[0]*v1, p0[1] + du[1]*u0 + dv[1]*v1, p0[2] + du[2]*u0 + dv[2]*v1];
        const checker = ((iu + iv) & 1) ? 8 : -6;
        pushQuad(a, bPt, c, d, r + checker, g + checker, b + checker, edgeCol, tag, n[0], n[1], n[2]);
      }
    }
  }

  function addBox(x0, y0, z0, x1, y1, z1, r, g, b, edgeCol, tag) {
    const t = tag || 0;
    // Top
    pushQuad([x0,y1,z0],[x1,y1,z0],[x1,y1,z1],[x0,y1,z1], r+18, g+18, b+20, edgeCol, t, 0, 1, 0);
    // Front (-Z faces viewer)
    pushQuad([x0,y0,z0],[x1,y0,z0],[x1,y1,z0],[x0,y1,z0], r+4, g+4, b+6, edgeCol, t, 0, 0, -1);
    // Back (+Z)
    pushQuad([x1,y0,z1],[x0,y0,z1],[x0,y1,z1],[x1,y1,z1], r-10, g-10, b-8, edgeCol, t, 0, 0, 1);
    // Left (-X)
    pushQuad([x0,y0,z1],[x0,y0,z0],[x0,y1,z0],[x0,y1,z1], r-6, g-6, b-4, edgeCol, t, -1, 0, 0);
    // Right (+X)
    pushQuad([x1,y0,z0],[x1,y0,z1],[x1,y1,z1],[x1,y1,z0], r-12, g-12, b-10, edgeCol, t, 1, 0, 0);
  }

  // Room dimensions: X [-3.2, 3.2], Y [0, 3.1], Z [-3.2, 4.4]
  const RX = 3.2, RY = 3.1, Z0 = -3.2, Z1 = 4.4;
  // Subdivided Floor (warm hardwood slate)
  addSubdividedQuad([-RX, 0, Z0], [RX*2, 0, 0], [0, 0, Z1-Z0], 6, 7, 56, 62, 78, 'rgba(148,163,184,0.22)', 2, [0,1,0]);
  // Subdivided Ceiling
  addSubdividedQuad([-RX, RY, Z0], [0, 0, Z1-Z0], [RX*2, 0, 0], 4, 4, 42, 50, 68, 'rgba(148,197,255,0.16)', 3, [0,-1,0]);
  // Far Front Wall (z = Z1)
  addSubdividedQuad([-RX, 0, Z1], [RX*2, 0, 0], [0, RY, 0], 5, 3, 66, 76, 98, 'rgba(148,197,255,0.24)', 3, [0,0,-1]);
  // Back Wall (z = Z0)
  addSubdividedQuad([RX, 0, Z0], [-RX*2, 0, 0], [0, RY, 0], 4, 3, 52, 60, 80, 'rgba(148,197,255,0.2)', 3, [0,0,1]);
  // Left Wall (x = -RX)
  addSubdividedQuad([-RX, 0, Z0], [0, 0, Z1-Z0], [0, RY, 0], 5, 3, 58, 68, 90, 'rgba(148,197,255,0.2)', 3, [1,0,0]);
  // Right Wall (x = RX)
  addSubdividedQuad([RX, 0, Z1], [0, 0, -(Z1-Z0)], [0, RY, 0], 5, 3, 54, 64, 86, 'rgba(148,197,255,0.2)', 3, [-1,0,0]);

  // Ceiling skylight luminaire
  pushQuad([-1.05, RY-0.02, 0.2], [-1.05, RY-0.02, 2.0], [1.05, RY-0.02, 2.0], [1.05, RY-0.02, 0.2], 215, 232, 255, 'rgba(255,255,255,0.85)', 1, 0, -1, 0);
  // Right wall panoramic window frame + sky glass
  pushQuad([RX-0.03, 0.95, 2.6], [RX-0.03, 0.95, 0.1], [RX-0.03, 2.5, 0.1], [RX-0.03, 2.5, 2.6], 116, 172, 255, 'rgba(219,234,254,0.85)', 1, -1, 0, 0);
  // Wall art frame on front wall
  addBox(-1.15, 1.55, Z1-0.06, 1.15, 2.48, Z1-0.01, 28, 36, 56, 'rgba(191,219,254,0.55)', 4);
  pushQuad([-0.98, 1.70, Z1-0.07], [0.98, 1.70, Z1-0.07], [0.98, 2.34, Z1-0.07], [-0.98, 2.34, Z1-0.07], 76, 123, 255, 'rgba(219,234,254,0.75)', 4, 0, 0, -1);

  // Woven Cobalt-Indigo Area Rug
  pushQuad([-1.95, 0.015, -0.35], [1.95, 0.015, -0.35], [1.95, 0.015, 2.45], [-1.95, 0.015, 2.45], 44, 62, 118, 'rgba(147,197,253,0.45)', 4, 0, 1, 0);
  pushQuad([-1.65, 0.02, -0.08], [1.65, 0.02, -0.08], [1.65, 0.02, 2.18], [-1.65, 0.02, 2.18], 58, 84, 152, 'rgba(191,219,254,0.35)', 4, 0, 1, 0);

  // 3D Modern Sofa (base, 3 cushions, backrest, 2 armrests)
  addBox(-1.65, 0.10, 2.45, 1.65, 0.42, 3.45, 62, 86, 134, 'rgba(148,197,255,0.45)', 0);
  addBox(-1.65, 0.42, 3.12, 1.65, 1.02, 3.48, 72, 98, 152, 'rgba(148,197,255,0.50)', 0);
  addBox(-1.82, 0.10, 2.42, -1.58, 0.72, 3.48, 54, 74, 118, 'rgba(148,197,255,0.42)', 0);
  addBox(1.58, 0.10, 2.42, 1.82, 0.72, 3.48, 54, 74, 118, 'rgba(148,197,255,0.42)', 0);
  for (let ci = 0; ci < 3; ci++) {
    const cx0 = -1.54 + ci * 1.04;
    addBox(cx0, 0.42, 2.48, cx0 + 0.98, 0.56, 3.10, 88, 118, 178, 'rgba(191,219,254,0.48)', 0);
  }

  // 3D Coffee Table (oak slab + 4 legs + glowing ceramic cup + book)
  addBox(-1.02, 0.42, 0.55, 1.02, 0.49, 1.50, 146, 110, 78, 'rgba(253,230,138,0.45)', 0);
  addBox(-0.92, 0.0, 0.64, -0.82, 0.42, 0.74, 88, 66, 48, 'rgba(253,230,138,0.28)', 0);
  addBox(0.82, 0.0, 0.64, 0.92, 0.42, 0.74, 88, 66, 48, 'rgba(253,230,138,0.28)', 0);
  addBox(-0.92, 0.0, 1.32, -0.82, 0.42, 1.42, 88, 66, 48, 'rgba(253,230,138,0.28)', 0);
  addBox(0.82, 0.0, 1.32, 0.92, 0.42, 1.42, 88, 66, 48, 'rgba(253,230,138,0.28)', 0);
  addBox(-0.35, 0.49, 0.86, 0.12, 0.54, 1.18, 96, 165, 250, 'rgba(219,234,254,0.7)', 4);
  addBox(0.36, 0.49, 0.92, 0.50, 0.61, 1.06, 244, 180, 120, 'rgba(255,255,255,0.7)', 1);

  // 3D Bookshelf on left wall
  addBox(-RX+0.02, 0.0, 0.45, -RX+0.44, 2.22, 2.35, 108, 82, 62, 'rgba(253,230,138,0.34)', 0);
  const bookCols = [[92,152,255],[248,113,113],[52,211,153],[251,191,36],[167,139,250]];
  for (let sh = 0; sh < 4; sh++) {
    const sy = 0.28 + sh * 0.48;
    for (let bi = 0; bi < 4; bi++) {
      const bc = bookCols[(sh * 3 + bi) % bookCols.length];
      const bz = 0.62 + bi * 0.40;
      addBox(-RX+0.26, sy, bz, -RX+0.47, sy + 0.30, bz + 0.28, bc[0], bc[1], bc[2], 'rgba(255,255,255,0.3)', 4);
    }
  }

  // Interactive Standing Lamp (front-right corner)
  addBox(2.25, 0.0, 3.25, 2.65, 0.08, 3.65, 70, 78, 94, 'rgba(203,213,225,0.4)', 0);
  addBox(2.41, 0.08, 3.41, 2.49, 1.72, 3.49, 130, 140, 158, 'rgba(226,232,240,0.4)', 0);
  addBox(2.18, 1.70, 3.18, 2.72, 2.12, 3.72, 252, 218, 148, 'rgba(255,244,214,0.9)', 1);

  // Start + Momentum Velocity Point Field (typed arrays, zero GC!)
  const PT_COUNT = 260;
  const ptX = new Float32Array(PT_COUNT);
  const ptY = new Float32Array(PT_COUNT);
  const ptZ = new Float32Array(PT_COUNT);
  const ptVx = new Float32Array(PT_COUNT);
  const ptVy = new Float32Array(PT_COUNT);
  const ptVz = new Float32Array(PT_COUNT);
  const ptFace = new Uint8Array(PT_COUNT);
  let seed = 1337;
  function rand() { seed = (seed * 1664525 + 1013904223) >>> 0; return seed / 4294967296; }
  for (let i = 0; i < PT_COUNT; i++) {
    const f = i % 5; // 0 floor, 1 front wall, 2 left wall, 3 right wall, 4 floating light mote
    ptFace[i] = f;
    if (f === 0) { ptX[i] = (rand()*2-1)*RX*0.95; ptY[i] = 0.04; ptZ[i] = Z0 + rand()*(Z1-Z0); }
    else if (f === 1) { ptX[i] = (rand()*2-1)*RX*0.95; ptY[i] = 0.15 + rand()*(RY-0.3); ptZ[i] = Z1 - 0.05; }
    else if (f === 2) { ptX[i] = -RX + 0.05; ptY[i] = 0.15 + rand()*(RY-0.3); ptZ[i] = Z0 + rand()*(Z1-Z0); }
    else if (f === 3) { ptX[i] = RX - 0.05; ptY[i] = 0.15 + rand()*(RY-0.3); ptZ[i] = Z0 + rand()*(Z1-Z0); }
    else { ptX[i] = (rand()*2-1)*RX*0.8; ptY[i] = 0.4 + rand()*(RY-0.7); ptZ[i] = -0.8 + rand()*4.4; }
    ptVx[i] = (rand() - 0.5) * 0.45;
    ptVy[i] = (rand() - 0.5) * 0.25;
    ptVz[i] = (rand() - 0.5) * 0.45;
  }

  // Reusable camera transform & Sutherland-Hodgman near-plane clipper
  let cosY = 1, sinY = 0, cosP = 1, sinP = 0;
  function toCam(x, y, z, out) {
    // CRITICAL: translate BEFORE yaw/pitch so camera turns around itself!
    const dx = x - cam.x;
    const dy = y - cam.y;
    const dz = z - cam.z;
    const rx = dx * cosY - dz * sinY;
    const rz = dx * sinY + dz * cosY;
    const py = dy * cosP - rz * sinP;
    const pz = dy * sinP + rz * cosP;
    out[0] = rx; out[1] = py; out[2] = pz;
  }

  const drawList = new Array(quads.length);
  const clipA = [[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0]];
  const tmpV = [[0,0,0],[0,0,0],[0,0,0],[0,0,0]];
  const projPts = new Float32Array(16);

  function clipPolyNear(inPts, count, outPts) {
    let outCount = 0;
    let prev = inPts[count - 1];
    let prevIn = prev[2] >= Z_NEAR;
    for (let i = 0; i < count; i++) {
      const cur = inPts[i];
      const curIn = cur[2] >= Z_NEAR;
      if (curIn !== prevIn) {
        const t = (Z_NEAR - prev[2]) / (cur[2] - prev[2]);
        const o = outPts[outCount++];
        o[0] = prev[0] + (cur[0] - prev[0]) * t;
        o[1] = prev[1] + (cur[1] - prev[1]) * t;
        o[2] = Z_NEAR;
      }
      if (curIn) {
        const o = outPts[outCount++];
        o[0] = cur[0]; o[1] = cur[1]; o[2] = cur[2];
      }
      prev = cur; prevIn = curIn;
    }
    return outCount;
  }

  // Dual-zone mobile touch (left thumb walks, right thumb looks) + keyboard + native stick
  const keys = Object.create(null);
  window.addEventListener('keydown', function (e) {
    const k = (e.key || '').toLowerCase();
    keys[k] = true;
    if (k === 'e') toggleLamp();
    if (k === 'l') toggleLab();
  });
  window.addEventListener('keyup', function (e) { keys[(e.key || '').toLowerCase()] = false; });

  let movePtr = null, moveOriginX = 0, moveOriginY = 0, moveCurX = 0, moveCurY = 0;
  let lookPtr = null, lookLastX = 0, lookLastY = 0;

  canvas.addEventListener('pointerdown', function (e) {
    if (e.clientX < width * 0.42 && movePtr === null) {
      movePtr = e.pointerId;
      moveOriginX = moveCurX = e.clientX;
      moveOriginY = moveCurY = e.clientY;
    } else if (lookPtr === null) {
      lookPtr = e.pointerId;
      lookLastX = e.clientX;
      lookLastY = e.clientY;
    }
  });
  window.addEventListener('pointermove', function (e) {
    if (e.pointerId === movePtr) {
      moveCurX = e.clientX;
      moveCurY = e.clientY;
    } else if (e.pointerId === lookPtr) {
      const dx = e.clientX - lookLastX;
      const dy = e.clientY - lookLastY;
      cam.yaw += dx * 0.0046;
      cam.pitch = Math.max(-0.95, Math.min(0.95, cam.pitch - dy * 0.0038));
      lookLastX = e.clientX;
      lookLastY = e.clientY;
    }
  });
  function releasePtr(e) {
    if (e.pointerId === movePtr) movePtr = null;
    if (e.pointerId === lookPtr) lookPtr = null;
  }
  window.addEventListener('pointerup', releasePtr);
  window.addEventListener('pointercancel', releasePtr);

  let handLift = 0;
  let nearWall = { side: 0, dist: 9, wx: 0, wy: 1.4, wz: Z1 };

  function updatePhysics(dt, time) {
    let forward = (keys['w'] || keys['arrowup'] ? 1 : 0) - (keys['s'] || keys['arrowdown'] ? 1 : 0);
    let strafe = (keys['d'] || keys['arrowright'] ? 1 : 0) - (keys['a'] || keys['arrowleft'] ? 1 : 0);

    // Support native FullscreenArcadeDialog virtual analog stick
    const sx = Number(window.__aioStickX || 0);
    const sy = Number(window.__aioStickY || 0);
    if (Math.abs(sx) > 0.08 || Math.abs(sy) > 0.08) {
      strafe += sx;
      forward -= sy;
    }
    if (movePtr !== null) {
      const mx = Math.max(-44, Math.min(44, moveCurX - moveOriginX)) / 44;
      const my = Math.max(-44, Math.min(44, moveCurY - moveOriginY)) / 44;
      strafe += mx;
      forward -= my;
    }

    const len = Math.hypot(forward, strafe);
    if (len > 1) { forward /= len; strafe /= len; }

    // Camera forward vector with translate-first yaw convention
    const fwdX = -Math.sin(cam.yaw), fwdZ = Math.cos(cam.yaw);
    const rgtX = Math.cos(cam.yaw), rgtZ = Math.sin(cam.yaw);
    const maxSpd = 3.2;
    const tvx = (fwdX * forward + rgtX * strafe) * maxSpd;
    const tvz = (fwdZ * forward + rgtZ * strafe) * maxSpd;
    const accel = 1 - Math.exp(-10 * dt);
    cam.vx += (tvx - cam.vx) * accel;
    cam.vz += (tvz - cam.vz) * accel;
    cam.x = Math.max(-RX + 0.42, Math.min(RX - 0.42, cam.x + cam.vx * dt));
    cam.z = Math.max(Z0 + 0.42, Math.min(Z1 - 0.42, cam.z + cam.vz * dt));

    const speed = Math.hypot(cam.vx, cam.vz);
    if (speed > 0.15) cam.bob += dt * (5.5 + speed * 1.4);
    cam.y = 1.56 + Math.sin(cam.bob) * 0.025 * Math.min(1, speed);

    // Closest wall proximity check (triggers first-person hands + wall child points)
    const dFront = Z1 - cam.z, dBack = cam.z - Z0, dLeft = cam.x + RX, dRight = RX - cam.x;
    const minD = Math.min(dFront, dBack, dLeft, dRight);
    nearWall.dist = minD;
    if (minD === dFront) { nearWall.side = 1; nearWall.wx = cam.x; nearWall.wz = Z1 - 0.03; }
    else if (minD === dBack) { nearWall.side = 2; nearWall.wx = cam.x; nearWall.wz = Z0 + 0.03; }
    else if (minD === dLeft) { nearWall.side = 3; nearWall.wx = -RX + 0.03; nearWall.wz = cam.z; }
    else { nearWall.side = 4; nearWall.wx = RX - 0.03; nearWall.wz = cam.z; }
    nearWall.wy = 1.38;

    const targetLift = minD < 1.25 ? Math.min(1, (1.25 - minD) / 0.78) : 0;
    handLift += (targetLift - handLift) * Math.min(1, dt * 7.5);

    // Step start + momentum velocity field points
    const boost = labMode === 1 ? 2.1 : 1.0;
    for (let i = 0; i < PT_COUNT; i++) {
      const f = ptFace[i];
      const wave = Math.sin(time * 1.6 + i * 0.37) * 0.32 * boost;
      const curl = Math.cos(time * 1.3 + i * 0.23) * 0.28 * boost;
      if (f === 0) {
        ptVx[i] = ptVx[i] * 0.96 + wave * dt;
        ptVz[i] = ptVz[i] * 0.96 + curl * dt;
        ptX[i] += ptVx[i] * dt; ptZ[i] += ptVz[i] * dt;
        if (ptX[i] < -RX) ptX[i] = RX; else if (ptX[i] > RX) ptX[i] = -RX;
        if (ptZ[i] < Z0) ptZ[i] = Z1; else if (ptZ[i] > Z1) ptZ[i] = Z0;
      } else if (f === 1) {
        ptVx[i] = ptVx[i] * 0.96 + wave * dt;
        ptVy[i] = ptVy[i] * 0.96 + curl * dt;
        ptX[i] += ptVx[i] * dt; ptY[i] += ptVy[i] * dt;
        if (ptX[i] < -RX) ptX[i] = RX; else if (ptX[i] > RX) ptX[i] = -RX;
        if (ptY[i] < 0.08) ptY[i] = RY - 0.08; else if (ptY[i] > RY - 0.08) ptY[i] = 0.08;
      } else if (f === 2 || f === 3) {
        ptVz[i] = ptVz[i] * 0.96 + wave * dt;
        ptVy[i] = ptVy[i] * 0.96 + curl * dt;
        ptZ[i] += ptVz[i] * dt; ptY[i] += ptVy[i] * dt;
        if (ptZ[i] < Z0) ptZ[i] = Z1; else if (ptZ[i] > Z1) ptZ[i] = Z0;
        if (ptY[i] < 0.08) ptY[i] = RY - 0.08; else if (ptY[i] > RY - 0.08) ptY[i] = 0.08;
      } else {
        ptX[i] += Math.sin(time * 0.7 + i) * 0.08 * dt * boost;
        ptY[i] += Math.cos(time * 0.9 + i * 0.5) * 0.06 * dt * boost;
        if (ptY[i] > RY - 0.2) ptY[i] = 0.3;
      }
    }
  }

  function drawHandCluster(cx, cy, mirror, lift, sway, time) {
    const s = Math.min(width, height) * 0.0022 * (1 + lift * 0.24);
    const spread = 1 + lift * 0.42;
    const baseCol = warmLamp ? '#fde68a' : '#bae6fd';
    const nodeCol = lift > 0.2 ? '#60a5fa' : '#e0f2fe';
    const wristX = cx + mirror * 16 * s, wristY = cy + 68 * s + sway;
    const palm = [
      [cx - mirror*18*s, cy + 28*s + sway],
      [cx + mirror*18*s, cy + 24*s + sway],
      [cx + mirror*24*s, cy - 10*s + sway],
      [cx - mirror*20*s, cy - 8*s + sway]
    ];
    // Connected point palm silhouette
    ctx.fillStyle = warmLamp ? 'rgba(218, 174, 148, 0.78)' : 'rgba(164, 198, 232, 0.72)';
    ctx.strokeStyle = baseCol;
    ctx.lineWidth = 1.6;
    ctx.beginPath();
    ctx.moveTo(wristX - mirror*12*s, wristY);
    for (let i = 0; i < 4; i++) ctx.lineTo(palm[i][0], palm[i][1]);
    ctx.lineTo(wristX + mirror*12*s, wristY);
    ctx.closePath();
    ctx.fill();
    ctx.stroke();

    // 5 articulated jointed fingers built from connected corner points
    const fingers = [
      [-22, -4, -36, -24, -42, -38],
      [-14, -10, -19, -38, -22, -58],
      [-2, -12, -2, -44, -2, -66],
      [10, -11, 12, -40, 14, -60],
      [21, -8, 27, -30, 31, -46]
    ];
    ctx.beginPath();
    for (let f = 0; f < 5; f++) {
      const fg = fingers[f];
      const curlY = (1 - lift) * Math.sin(time * 2 + f * 0.6) * 3.5;
      const x0 = cx + mirror * fg[0] * s;
      const y0 = cy + fg[1] * s + sway;
      const x1 = cx + mirror * fg[2] * spread * s;
      const y1 = cy + (fg[3] + curlY) * s + sway;
      const x2 = cx + mirror * fg[4] * spread * s;
      const y2 = cy + (fg[5] + curlY * 1.6) * s + sway;
      ctx.moveTo(x0, y0); ctx.lineTo(x1, y1); ctx.lineTo(x2, y2);
    }
    ctx.stroke();

    // Glowing joint nodes
    ctx.fillStyle = nodeCol;
    for (let f = 0; f < 5; f++) {
      const fg = fingers[f];
      const x2 = cx + mirror * fg[4] * spread * s;
      const y2 = cy + fg[5] * s + sway;
      ctx.fillRect(x2 - 2.2, y2 - 2.2, 4.4, 4.4);
    }
  }

  let lastTime = performance.now();
  let fpsFrames = 0, fpsLast = lastTime, currentFps = 60, lowFpsStreak = 0;
  const ptOut = [0, 0, 0];

  function render(now) {
    syncViewport(false);
    const dt = Math.min(0.05, Math.max(0.001, (now - lastTime) / 1000));
    lastTime = now;
    const time = now * 0.001;

    fpsFrames++;
    if (now - fpsLast >= 700) {
      currentFps = Math.round((fpsFrames * 1000) / Math.max(1, now - fpsLast));
      fpsFrames = 0;
      fpsLast = now;
      if (currentFps < 40 && dprCap > 1.0) {
        lowFpsStreak++;
        if (lowFpsStreak >= 2) { dprCap = 1.0; syncViewport(true); }
      } else {
        lowFpsStreak = 0;
      }
      statsEl.textContent = 'FPS ' + currentFps + ' · PTS ' + (corners.length / 3 + PT_COUNT) + ' · ' + LAB_NAMES[labMode];
      if (typeof console !== 'undefined' && console.debug) console.debug('__AIO_FPS__:' + currentFps);
    }

    updatePhysics(dt, time);

    // Sky-slate ambient backdrop (never pitch black!)
    ctx.fillStyle = warmLamp ? '#111827' : '#0b1426';
    ctx.fillRect(0, 0, width, height);

    cosY = Math.cos(cam.yaw); sinY = Math.sin(cam.yaw);
    cosP = Math.cos(cam.pitch); sinP = Math.sin(cam.pitch);
    const halfW = width * 0.5, halfH = height * 0.5;

    // Transform, near-clip, and depth-sort quads
    let visCount = 0;
    for (let i = 0; i < quads.length; i++) {
      const q = quads[i];
      toCam(q.v[0][0], q.v[0][1], q.v[0][2], tmpV[0]);
      toCam(q.v[1][0], q.v[1][1], q.v[1][2], tmpV[1]);
      toCam(q.v[2][0], q.v[2][1], q.v[2][2], tmpV[2]);
      toCam(q.v[3][0], q.v[3][1], q.v[3][2], tmpV[3]);
      if (tmpV[0][2] < Z_NEAR && tmpV[1][2] < Z_NEAR && tmpV[2][2] < Z_NEAR && tmpV[3][2] < Z_NEAR) continue;
      const depth = (tmpV[0][2] + tmpV[1][2] + tmpV[2][2] + tmpV[3][2]) * 0.25;
      let slot = drawList[visCount];
      if (!slot) slot = drawList[visCount] = { q: q, depth: depth, v: [[0,0,0],[0,0,0],[0,0,0],[0,0,0]] };
      slot.q = q;
      slot.depth = depth;
      for (let k = 0; k < 4; k++) {
        slot.v[k][0] = tmpV[k][0]; slot.v[k][1] = tmpV[k][1]; slot.v[k][2] = tmpV[k][2];
      }
      visCount++;
    }

    // Insertion-like fast sort for painter's order (nearly sorted frame-to-frame!)
    for (let i = 1; i < visCount; i++) {
      const item = drawList[i];
      const d = item.depth;
      let j = i - 1;
      while (j >= 0 && drawList[j].depth < d) {
        drawList[j + 1] = drawList[j];
        j--;
      }
      drawList[j + 1] = item;
    }

    const warmR = warmLamp ? 1.12 : 0.88;
    const warmG = warmLamp ? 1.04 : 1.02;
    const warmB = warmLamp ? 0.90 : 1.18;

    ctx.lineWidth = labMode === 3 ? 1.4 : 0.9;
    for (let i = 0; i < visCount; i++) {
      const slot = drawList[i];
      const q = slot.q;
      const cCount = clipPolyNear(slot.v, 4, clipA);
      if (cCount < 3) continue;

      let minX = 1e9, maxX = -1e9, minY = 1e9, maxY = -1e9;
      for (let k = 0; k < cCount; k++) {
        const iz = fov / clipA[k][2];
        const sx = halfW + clipA[k][0] * iz;
        const sy = halfH - clipA[k][1] * iz;
        projPts[k * 2] = sx;
        projPts[k * 2 + 1] = sy;
        if (sx < minX) minX = sx; if (sx > maxX) maxX = sx;
        if (sy < minY) minY = sy; if (sy > maxY) maxY = sy;
      }
      if (maxX < 0 || minX > width || maxY < 0 || minY > height) continue;

      ctx.beginPath();
      ctx.moveTo(projPts[0], projPts[1]);
      for (let k = 1; k < cCount; k++) ctx.lineTo(projPts[k * 2], projPts[k * 2 + 1]);
      ctx.closePath();

      if (labMode !== 3) {
        const fog = q.tag === 1 ? 1.0 : Math.max(0.42, 1.08 - slot.depth * 0.085);
        let r = q.r * fog * warmR;
        let g = q.g * fog * warmG;
        let b = q.b * fog * warmB;
        if (labMode === 2 && q.tag !== 1) {
          const flip = Math.sin(q.v[0][0] * 2.4 + q.v[0][2] * 2.1 + time * 3.1) * Math.cos(q.v[0][1] * 2.8 - time * 2.2);
          const mul = flip > 0 ? 1.32 : 0.56;
          r *= mul; g *= mul; b *= mul;
        } else if (labMode === 1 && q.tag !== 1) {
          r *= 0.62; g *= 0.72; b *= 0.92;
        }
        ctx.fillStyle = 'rgb(' + Math.min(255, Math.max(0, r | 0)) + ',' + Math.min(255, Math.max(0, g | 0)) + ',' + Math.min(255, Math.max(0, b | 0)) + ')';
        ctx.fill();
      }
      ctx.strokeStyle = labMode === 3 ? (q.tag === 1 ? '#fde68a' : '#60a5fa') : q.edge;
      ctx.stroke();
    }

    // Batched start+momentum velocity surface field points
    ctx.fillStyle = labMode === 1 ? '#7dd3fc' : (warmLamp ? 'rgba(253,230,138,0.68)' : 'rgba(147,197,253,0.78)');
    if (labMode === 1) {
      ctx.strokeStyle = 'rgba(96, 165, 250, 0.55)';
      ctx.lineWidth = 1.2;
      ctx.beginPath();
    }
    for (let i = 0; i < PT_COUNT; i++) {
      toCam(ptX[i], ptY[i], ptZ[i], ptOut);
      if (ptOut[2] < Z_NEAR) continue;
      const iz = fov / ptOut[2];
      const sx = halfW + ptOut[0] * iz;
      const sy = halfH - ptOut[1] * iz;
      if (sx < -4 || sx > width + 4 || sy < -4 || sy > height + 4) continue;
      const sz = Math.max(1.5, Math.min(5.2, iz * (labMode === 1 ? 0.022 : 0.014)));
      ctx.fillRect(sx - sz * 0.5, sy - sz * 0.5, sz, sz);
      if (labMode === 1) {
        toCam(ptX[i] - ptVx[i] * 0.25, ptY[i] - ptVy[i] * 0.25, ptZ[i] - ptVz[i] * 0.25, tmpV[0]);
        if (tmpV[0][2] >= Z_NEAR) {
          const iz2 = fov / tmpV[0][2];
          ctx.moveTo(sx, sy);
          ctx.lineTo(halfW + tmpV[0][0] * iz2, halfH - tmpV[0][1] * iz2);
        }
      }
    }
    if (labMode === 1) ctx.stroke();

    // Glowing corner point anchors
    ctx.fillStyle = labMode === 3 ? '#ffffff' : 'rgba(186,230,253,0.65)';
    for (let i = 0; i < corners.length; i += 3) {
      toCam(corners[i], corners[i + 1], corners[i + 2], ptOut);
      if (ptOut[2] < Z_NEAR || ptOut[2] > 9.5) continue;
      const iz = fov / ptOut[2];
      const sx = halfW + ptOut[0] * iz;
      const sy = halfH - ptOut[1] * iz;
      if (sx < 0 || sx > width || sy < 0 || sy > height) continue;
      const ps = labMode === 3 ? 3.4 : 2.3;
      ctx.fillRect(sx - ps * 0.5, sy - ps * 0.5, ps, ps);
    }

    // Dynamic wall-proximity child points rippling where hands approach!
    if (handLift > 0.05) {
      const rings = 3, perRing = 12;
      ctx.fillStyle = 'rgba(96, 165, 250, ' + (0.35 + handLift * 0.6).toFixed(2) + ')';
      for (let r = 1; r <= rings; r++) {
        const rad = r * 0.22 + ((time * 0.45) % 0.22);
        for (let k = 0; k < perRing; k++) {
          const a = (k / perRing) * Math.PI * 2 + time * 0.8 * (r % 2 ? 1 : -1);
          const u = Math.cos(a) * rad, v = Math.sin(a) * rad;
          let wx = nearWall.wx, wy = nearWall.wy + v, wz = nearWall.wz;
          if (nearWall.side === 1 || nearWall.side === 2) wx += u; else wz += u;
          toCam(wx, wy, wz, ptOut);
          if (ptOut[2] < Z_NEAR) continue;
          const iz = fov / ptOut[2];
          const sx = halfW + ptOut[0] * iz;
          const sy = halfH - ptOut[1] * iz;
          const sz = Math.max(2.5, Math.min(7, iz * 0.025));
          ctx.fillRect(sx - sz * 0.5, sy - sz * 0.5, sz, sz);
        }
      }
    }

    // Subtle crosshair reticle
    ctx.fillStyle = 'rgba(255,255,255,0.55)';
    ctx.fillRect(halfW - 1.5, halfH - 1.5, 3, 3);

    // Articulated First-Person Point-Cluster Hands (raise on wall proximity!)
    const sway = Math.sin(cam.bob) * 5;
    const baseY = height - (56 + handLift * Math.min(130, height * 0.26));
    drawHandCluster(width * (0.28 + handLift * 0.06), baseY, 1, handLift, sway, time);
    drawHandCluster(width * (0.72 - handLift * 0.06), baseY, -1, handLift, -sway, time);

    // Subtle left-thumb virtual joystick indicator while dragging
    if (movePtr !== null) {
      ctx.strokeStyle = 'rgba(147,197,253,0.45)';
      ctx.lineWidth = 2;
      ctx.beginPath(); ctx.arc(moveOriginX, moveOriginY, 40, 0, Math.PI * 2); ctx.stroke();
      const dx = Math.max(-36, Math.min(36, moveCurX - moveOriginX));
      const dy = Math.max(-36, Math.min(36, moveCurY - moveOriginY));
      ctx.fillStyle = 'rgba(96,165,250,0.72)';
      ctx.beginPath(); ctx.arc(moveOriginX + dx, moveOriginY + dy, 16, 0, Math.PI * 2); ctx.fill();
    }

    requestAnimationFrame(render);
  }
  requestAnimationFrame(render);
})();
</script>
</body>
</html>
        """.trimIndent()
    ),
    POINTSCAPE_PT_HORROR(
        id = "pointscape_pt",
        title = "The Corridor: Loop 0 (P.T. Horror)",
        description = "Looping 3D surface-field corridor with flashlight cone, radio trigger, shifting walls, and the ~2.4m connected-point entity.",
        engineType = GameEngineType.POINTSCAPE,
        htmlContent = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover">
<title>The Corridor: Loop 0</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; user-select: none; -webkit-user-select: none; }
  html, body { width: 100%; height: 100%; overflow: hidden; background: #0c0910; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; color: #e2e8f0; touch-action: none; }
  canvas { display: block; width: 100%; height: 100%; touch-action: none; }
  #hud { position: fixed; top: 10px; left: 10px; right: 10px; display: flex; justify-content: space-between; align-items: center; pointer-events: none; z-index: 10; font-size: 10px; }
  .pill { background: rgba(14, 8, 14, 0.80); border: 1px solid rgba(248, 113, 113, 0.36); color: #fecaca; padding: 6px 10px; border-radius: 8px; }
  #radio-btn { pointer-events: auto; background: rgba(185, 28, 28, 0.88); color: #fff; border: 1px solid rgba(254, 202, 202, 0.5); padding: 7px 12px; border-radius: 999px; font-weight: 700; font-size: 10px; font-family: inherit; cursor: pointer; }
  #overlay { position: fixed; bottom: 10px; left: 50%; transform: translateX(-50%); background: rgba(14, 8, 14, 0.78); border: 1px solid rgba(239, 68, 68, 0.35); padding: 5px 14px; border-radius: 999px; font-size: 9.5px; color: #fca5a5; white-space: nowrap; pointer-events: none; z-index: 10; }
</style>
</head>
<body>
<div id="hud">
  <div class="pill" id="stats">LOOP 0 · FPS 60 · CORRIDOR</div>
  <button id="radio-btn" type="button">RADIO (E)</button>
</div>
<div id="overlay">Left drag: walk · Right drag: look · Reach the end door</div>
<canvas id="c"></canvas>
<script>
(function () {
  const canvas = document.getElementById('c');
  const ctx = canvas.getContext('2d', { alpha: false }) || canvas.getContext('2d');
  const statsEl = document.getElementById('stats');
  const overlayEl = document.getElementById('overlay');
  const radioBtn = document.getElementById('radio-btn');

  let w = 360, h = 640, dpr = 1, dprCap = 1.5, fov = 360;
  function syncSize(force) {
    const rect = canvas.getBoundingClientRect ? canvas.getBoundingClientRect() : { width: 0, height: 0 };
    const nw = Math.max(240, Math.round(rect.width || window.innerWidth || 360));
    const nh = Math.max(200, Math.round(rect.height || window.innerHeight || 640));
    const nd = Math.min(window.devicePixelRatio || 1, dprCap);
    if (!force && nw === w && nh === h && Math.abs(nd - dpr) < 0.05) return;
    w = nw; h = nh; dpr = nd;
    canvas.width = Math.max(1, Math.floor(w * dpr));
    canvas.height = Math.max(1, Math.floor(h * dpr));
    if (ctx && ctx.setTransform) ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    fov = Math.min(w, h) * 0.94;
  }
  syncSize(true);
  window.addEventListener('resize', function () { syncSize(true); });
  if (typeof ResizeObserver !== 'undefined') {
    try { new ResizeObserver(function () { syncSize(false); }).observe(canvas); } catch (_) {}
  }

  const Z_NEAR = 0.14;
  const HW = 1.65, HH = 3.05, Z_START = -4.0, Z_END = 14.0;
  const cam = { x: 0, y: 1.58, z: -2.4, vx: 0, vz: 0, yaw: 0, pitch: -0.02, bob: 0 };
  let loopIndex = 0;
  let entityZ = 10.6;
  let radioActive = false;

  let ac = null;
  function pulseAudio(freq, dur, type) {
    try {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return;
      if (!ac) ac = new AC();
      if (ac.state === 'suspended') ac.resume();
      const now = ac.currentTime;
      const o = ac.createOscillator(), g = ac.createGain();
      o.type = type || 'triangle';
      o.frequency.setValueAtTime(freq, now);
      o.frequency.exponentialRampToValueAtTime(Math.max(40, freq * 0.65), now + dur);
      g.gain.setValueAtTime(0.05, now);
      g.gain.exponentialRampToValueAtTime(0.001, now + dur);
      o.connect(g); g.connect(ac.destination);
      o.start(now); o.stop(now + dur + 0.02);
    } catch (_) {}
  }
  function toggleRadio() {
    radioActive = !radioActive;
    radioBtn.textContent = radioActive ? 'TAPE: ON' : 'RADIO (E)';
    overlayEl.textContent = radioActive ? 'TAPE 0' + (loopIndex + 1) + ': "LOOK BEHIND YOU..."' : 'LOOP ' + loopIndex + ' · REACH THE END DOOR';
    pulseAudio(radioActive ? 190 : 120, 0.25, 'sawtooth');
  }
  radioBtn.addEventListener('click', toggleRadio);

  // Build segmented hallway quads with wainscoting, floor tiles, lamps, table, radio, door
  const quads = [];
  function qPush(v0, v1, v2, v3, r, g, b, edge, emissive) {
    quads.push({ v: [v0, v1, v2, v3], r: r, g: g, b: b, edge: edge, em: !!emissive });
  }
  const segs = 10;
  const dz = (Z_END - Z_START) / segs;
  for (let s = 0; s < segs; s++) {
    const z0 = Z_START + s * dz, z1 = z0 + dz;
    const alt = (s & 1) ? 7 : -5;
    // Floor tile
    qPush([-HW,0,z0],[HW,0,z0],[HW,0,z1],[-HW,0,z1], 56+alt, 48+alt, 52+alt, 'rgba(203,213,225,0.22)', false);
    // Ceiling
    qPush([-HW,HH,z0],[-HW,HH,z1],[HW,HH,z1],[HW,HH,z0], 38+alt, 34+alt, 44+alt, 'rgba(148,163,184,0.16)', false);
    // Left wall upper + lower wainscoting
    qPush([-HW,0,z0],[-HW,0,z1],[-HW,0.95,z1],[-HW,0.95,z0], 62+alt, 44+alt, 42+alt, 'rgba(253,186,116,0.22)', false);
    qPush([-HW,0.95,z0],[-HW,0.95,z1],[-HW,HH,z1],[-HW,HH,z0], 78+alt, 70+alt, 66+alt, 'rgba(226,232,240,0.20)', false);
    // Right wall upper + lower wainscoting
    qPush([HW,0,z1],[HW,0,z0],[HW,0.95,z0],[HW,0.95,z1], 58+alt, 42+alt, 40+alt, 'rgba(253,186,116,0.22)', false);
    qPush([HW,0.95,z1],[HW,0.95,z0],[HW,HH,z0],[HW,HH,z1], 74+alt, 66+alt, 64+alt, 'rgba(226,232,240,0.20)', false);
    // Overhead hanging strip lamps every 3 segments
    if (s === 2 || s === 5 || s === 8) {
      const zm = (z0 + z1) * 0.5;
      qPush([-0.38,HH-0.05,zm-0.14],[-0.38,HH-0.05,zm+0.14],[0.38,HH-0.05,zm+0.14],[0.38,HH-0.05,zm-0.14], 255, 198, 148, 'rgba(255,244,214,0.9)', true);
    }
  }
  // End wall + Exit Door
  qPush([-HW,0,Z_END],[HW,0,Z_END],[HW,HH,Z_END],[-HW,HH,Z_END], 54, 46, 52, 'rgba(248,113,113,0.25)', false);
  qPush([-0.55,0,Z_END-0.03],[0.55,0,Z_END-0.03],[0.55,2.22,Z_END-0.03],[-0.55,2.22,Z_END-0.03], 108, 66, 52, 'rgba(252,165,165,0.75)', false);
  qPush([0.36,1.02,Z_END-0.06],[0.46,1.02,Z_END-0.06],[0.46,1.10,Z_END-0.06],[0.36,1.10,Z_END-0.06], 253, 224, 71, 'rgba(255,255,255,0.9)', true);
  // Start back wall
  qPush([HW,0,Z_START],[-HW,0,Z_START],[-HW,HH,Z_START],[HW,HH,Z_START], 44, 38, 46, 'rgba(148,163,184,0.2)', false);
  // Wooden table + glowing radio on right side (z = 2.4)
  qPush([0.92,0.78,2.0],[1.62,0.78,2.0],[1.62,0.78,3.2],[0.92,0.78,3.2], 124, 86, 58, 'rgba(253,230,138,0.45)', false);
  qPush([0.92,0,2.0],[0.92,0,3.2],[0.92,0.78,3.2],[0.92,0.78,2.0], 82, 56, 38, 'rgba(253,230,138,0.3)', false);
  qPush([1.14,0.78,2.35],[1.48,0.78,2.35],[1.48,1.02,2.35],[1.14,1.02,2.35], 220, 64, 64, 'rgba(254,202,202,0.9)', true);
  qPush([1.14,0.78,2.35],[1.14,0.78,2.82],[1.14,1.02,2.82],[1.14,1.02,2.35], 180, 48, 48, 'rgba(254,202,202,0.9)', true);

  // Drifting dust-mote velocity points
  const DUST = 110;
  const dxArr = new Float32Array(DUST), dyArr = new Float32Array(DUST), dzArr = new Float32Array(DUST);
  let sd = 99;
  function rn() { sd = (sd * 1664525 + 1013904223) >>> 0; return sd / 4294967296; }
  for (let i = 0; i < DUST; i++) {
    dxArr[i] = (rn() * 2 - 1) * (HW - 0.15);
    dyArr[i] = 0.25 + rn() * (HH - 0.5);
    dzArr[i] = Z_START + rn() * (Z_END - Z_START);
  }

  let cosY = 1, sinY = 0, cosP = 1, sinP = 0;
  function toCam(x, y, z, out) {
    const dx = x - cam.x, dy = y - cam.y, dz0 = z - cam.z;
    const rx = dx * cosY - dz0 * sinY;
    const rz = dx * sinY + dz0 * cosY;
    out[0] = rx;
    out[1] = dy * cosP - rz * sinP;
    out[2] = dy * sinP + rz * cosP;
  }
  const clipA = [[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0],[0,0,0]];
  const tmpV = [[0,0,0],[0,0,0],[0,0,0],[0,0,0]];
  const drawList = new Array(quads.length);
  const pBuf = new Float32Array(16);

  function clipNear(inPts, count, outPts) {
    let oc = 0, prev = inPts[count - 1], pin = prev[2] >= Z_NEAR;
    for (let i = 0; i < count; i++) {
      const cur = inPts[i], cin = cur[2] >= Z_NEAR;
      if (cin !== pin) {
        const t = (Z_NEAR - prev[2]) / (cur[2] - prev[2]);
        const o = outPts[oc++];
        o[0] = prev[0] + (cur[0] - prev[0]) * t;
        o[1] = prev[1] + (cur[1] - prev[1]) * t;
        o[2] = Z_NEAR;
      }
      if (cin) { const o = outPts[oc++]; o[0] = cur[0]; o[1] = cur[1]; o[2] = cur[2]; }
      prev = cur; pin = cin;
    }
    return oc;
  }

  const keys = Object.create(null);
  window.addEventListener('keydown', function (e) {
    const k = (e.key || '').toLowerCase();
    keys[k] = true;
    if (k === 'e') toggleRadio();
  });
  window.addEventListener('keyup', function (e) { keys[(e.key || '').toLowerCase()] = false; });

  let mPtr = null, mOx = 0, mOy = 0, mCx = 0, mCy = 0;
  let lPtr = null, lLx = 0, lLy = 0;
  canvas.addEventListener('pointerdown', function (e) {
    if (e.clientX < w * 0.42 && mPtr === null) { mPtr = e.pointerId; mOx = mCx = e.clientX; mOy = mCy = e.clientY; }
    else if (lPtr === null) { lPtr = e.pointerId; lLx = e.clientX; lLy = e.clientY; }
  });
  window.addEventListener('pointermove', function (e) {
    if (e.pointerId === mPtr) { mCx = e.clientX; mCy = e.clientY; }
    else if (e.pointerId === lPtr) {
      cam.yaw += (e.clientX - lLx) * 0.0046;
      cam.pitch = Math.max(-0.85, Math.min(0.85, cam.pitch - (e.clientY - lLy) * 0.0038));
      lLx = e.clientX; lLy = e.clientY;
    }
  });
  function up(e) { if (e.pointerId === mPtr) mPtr = null; if (e.pointerId === lPtr) lPtr = null; }
  window.addEventListener('pointerup', up);
  window.addEventListener('pointercancel', up);

  // Connected-point ~2.4m gaunt entity drawing
  const ePt = [0, 0, 0], ePt2 = [0, 0, 0];
  function drawSeg3D(a, b, halfW, halfH) {
    toCam(a[0], a[1], a[2], ePt);
    toCam(b[0], b[1], b[2], ePt2);
    if (ePt[2] < Z_NEAR && ePt2[2] < Z_NEAR) return;
    if (ePt[2] < Z_NEAR) {
      const t = (Z_NEAR - ePt[2]) / (ePt2[2] - ePt[2]);
      ePt[0] += (ePt2[0] - ePt[0]) * t; ePt[1] += (ePt2[1] - ePt[1]) * t; ePt[2] = Z_NEAR;
    } else if (ePt2[2] < Z_NEAR) {
      const t = (Z_NEAR - ePt2[2]) / (ePt[2] - ePt2[2]);
      ePt2[0] += (ePt[0] - ePt2[0]) * t; ePt2[1] += (ePt[1] - ePt2[1]) * t; ePt2[2] = Z_NEAR;
    }
    const i1 = fov / ePt[2], i2 = fov / ePt2[2];
    ctx.moveTo(halfW + ePt[0] * i1, halfH - ePt[1] * i1);
    ctx.lineTo(halfW + ePt2[0] * i2, halfH - ePt2[1] * i2);
  }

  let last = performance.now(), frames = 0, fLast = last, fps = 60;
  function frame(now) {
    syncSize(false);
    const dt = Math.min(0.05, Math.max(0.001, (now - last) / 1000));
    last = now;
    const t = now * 0.001;
    frames++;
    if (now - fLast >= 700) {
      fps = Math.round((frames * 1000) / Math.max(1, now - fLast));
      frames = 0; fLast = now;
      if (fps < 40 && dprCap > 1.0) { dprCap = 1.0; syncSize(true); }
      statsEl.textContent = 'LOOP ' + loopIndex + ' · FPS ' + fps + ' · DIST ' + Math.max(0, entityZ - cam.z).toFixed(1) + 'm';
      if (typeof console !== 'undefined' && console.debug) console.debug('__AIO_FPS__:' + fps);
    }

    let fwd = (keys['w'] || keys['arrowup'] ? 1 : 0) - (keys['s'] || keys['arrowdown'] ? 1 : 0);
    let str = (keys['d'] || keys['arrowright'] ? 1 : 0) - (keys['a'] || keys['arrowleft'] ? 1 : 0);
    const sx = Number(window.__aioStickX || 0), sy = Number(window.__aioStickY || 0);
    if (Math.abs(sx) > 0.08 || Math.abs(sy) > 0.08) { str += sx; fwd -= sy; }
    if (mPtr !== null) {
      str += Math.max(-42, Math.min(42, mCx - mOx)) / 42;
      fwd -= Math.max(-42, Math.min(42, mCy - mOy)) / 42;
    }
    const ln = Math.hypot(fwd, str);
    if (ln > 1) { fwd /= ln; str /= ln; }
    const fx = -Math.sin(cam.yaw), fz = Math.cos(cam.yaw);
    const rx = Math.cos(cam.yaw), rz = Math.sin(cam.yaw);
    cam.vx += ((fx * fwd + rx * str) * 2.9 - cam.vx) * Math.min(1, dt * 10);
    cam.vz += ((fz * fwd + rz * str) * 2.9 - cam.vz) * Math.min(1, dt * 10);
    cam.x = Math.max(-HW + 0.36, Math.min(HW - 0.36, cam.x + cam.vx * dt));
    cam.z = Math.max(Z_START + 0.4, cam.z + cam.vz * dt);
    const spd = Math.hypot(cam.vx, cam.vz);
    if (spd > 0.1) cam.bob += dt * (5 + spd * 1.6);
    cam.y = 1.56 + Math.sin(cam.bob) * 0.028 * Math.min(1, spd);

    // Loop corridor when reaching exit door
    if (cam.z >= Z_END - 0.7) {
      loopIndex++;
      cam.z = Z_START + 1.2;
      entityZ = Math.max(4.5, 11.2 - loopIndex * 0.7);
      overlayEl.textContent = 'LOOP ' + loopIndex + ' · THE HALLWAY SHIFTED';
      pulseAudio(95, 0.35, 'sine');
    }
    entityZ = Math.max(cam.z + 2.3, entityZ - dt * (0.28 + loopIndex * 0.06));

    const flicker = 0.86 + 0.14 * Math.sin(t * 7.3) * Math.cos(t * 17.1);
    const redShift = loopIndex > 0 ? Math.min(0.45, loopIndex * 0.14) : 0;

    ctx.fillStyle = '#0e0a12';
    ctx.fillRect(0, 0, w, h);

    cosY = Math.cos(cam.yaw); sinY = Math.sin(cam.yaw);
    cosP = Math.cos(cam.pitch); sinP = Math.sin(cam.pitch);
    const halfW = w * 0.5, halfH = h * 0.5;

    let vc = 0;
    for (let i = 0; i < quads.length; i++) {
      const q = quads[i];
      toCam(q.v[0][0], q.v[0][1], q.v[0][2], tmpV[0]);
      toCam(q.v[1][0], q.v[1][1], q.v[1][2], tmpV[1]);
      toCam(q.v[2][0], q.v[2][1], q.v[2][2], tmpV[2]);
      toCam(q.v[3][0], q.v[3][1], q.v[3][2], tmpV[3]);
      if (tmpV[0][2] < Z_NEAR && tmpV[1][2] < Z_NEAR && tmpV[2][2] < Z_NEAR && tmpV[3][2] < Z_NEAR) continue;
      const d = (tmpV[0][2] + tmpV[1][2] + tmpV[2][2] + tmpV[3][2]) * 0.25;
      let slot = drawList[vc];
      if (!slot) slot = drawList[vc] = { q: q, d: d, v: [[0,0,0],[0,0,0],[0,0,0],[0,0,0]] };
      slot.q = q; slot.d = d;
      for (let k = 0; k < 4; k++) { slot.v[k][0]=tmpV[k][0]; slot.v[k][1]=tmpV[k][1]; slot.v[k][2]=tmpV[k][2]; }
      vc++;
    }
    for (let i = 1; i < vc; i++) {
      const it = drawList[i], d = it.d;
      let j = i - 1;
      while (j >= 0 && drawList[j].d < d) { drawList[j+1] = drawList[j]; j--; }
      drawList[j+1] = it;
    }

    ctx.lineWidth = 0.9;
    for (let i = 0; i < vc; i++) {
      const sl = drawList[i], q = sl.q;
      const cc = clipNear(sl.v, 4, clipA);
      if (cc < 3) continue;
      for (let k = 0; k < cc; k++) {
        const iz = fov / clipA[k][2];
        pBuf[k*2] = halfW + clipA[k][0] * iz;
        pBuf[k*2+1] = halfH - clipA[k][1] * iz;
      }
      ctx.beginPath();
      ctx.moveTo(pBuf[0], pBuf[1]);
      for (let k = 1; k < cc; k++) ctx.lineTo(pBuf[k*2], pBuf[k*2+1]);
      ctx.closePath();
      // Warm flashlight beam falloff so corridor is clearly visible, moody, never solid black
      const light = q.em ? (0.9 + 0.1 * flicker) : Math.max(0.30, (1.18 - sl.d * 0.068) * flicker);
      const rr = Math.min(255, (q.r * light * (1.12 + redShift)) | 0);
      const gg = Math.min(255, (q.g * light * (0.98 - redShift * 0.35)) | 0);
      const bb = Math.min(255, (q.b * light * (0.96 - redShift * 0.3)) | 0);
      ctx.fillStyle = 'rgb(' + rr + ',' + gg + ',' + bb + ')';
      ctx.fill();
      ctx.strokeStyle = q.edge;
      ctx.stroke();
    }

    // Articulated ~2.4m gaunt connected-point entity
    const swayX = Math.sin(t * 2.1) * 0.11;
    const twitchY = Math.sin(t * 11.4) * 0.02;
    const ex = swayX, ez = entityZ;
    ctx.strokeStyle = 'rgba(248, 113, 113, ' + (0.68 + 0.28 * Math.sin(t * 5)).toFixed(2) + ')';
    ctx.lineWidth = 2.2;
    ctx.beginPath();
    // Legs (0 -> 1.15m)
    drawSeg3D([ex-0.18, 0, ez], [ex-0.12, 1.12, ez], halfW, halfH);
    drawSeg3D([ex+0.18, 0, ez], [ex+0.12, 1.12, ez], halfW, halfH);
    // Elongated ribcage / torso (1.12 -> 2.04m)
    drawSeg3D([ex-0.12, 1.12, ez], [ex+0.12, 1.12, ez], halfW, halfH);
    drawSeg3D([ex, 1.12, ez], [ex, 2.02 + twitchY, ez], halfW, halfH);
    drawSeg3D([ex-0.38, 1.98 + twitchY, ez], [ex+0.38, 1.98 + twitchY, ez], halfW, halfH);
    drawSeg3D([ex-0.38, 1.98 + twitchY, ez], [ex-0.14, 1.18, ez], halfW, halfH);
    drawSeg3D([ex+0.38, 1.98 + twitchY, ez], [ex+0.14, 1.18, ez], halfW, halfH);
    // Long hanging arms
    drawSeg3D([ex-0.38, 1.98 + twitchY, ez], [ex-0.46, 1.24, ez-0.15], halfW, halfH);
    drawSeg3D([ex-0.46, 1.24, ez-0.15], [ex-0.36, 0.52, ez-0.28], halfW, halfH);
    drawSeg3D([ex+0.38, 1.98 + twitchY, ez], [ex+0.46, 1.24, ez-0.15], halfW, halfH);
    drawSeg3D([ex+0.46, 1.24, ez-0.15], [ex+0.36, 0.52, ez-0.28], halfW, halfH);
    // Neck
    drawSeg3D([ex, 2.02 + twitchY, ez], [ex + Math.sin(t*3.7)*0.04, 2.26 + twitchY, ez-0.06], halfW, halfH);
    ctx.stroke();

    // Entity head + glowing eyes + grinning point arc (scaled properly by perspective!)
    toCam(ex + Math.sin(t*3.7)*0.04, 2.34 + twitchY, ez - 0.06, ePt);
    if (ePt[2] >= Z_NEAR) {
      const iz = fov / ePt[2];
      const hx = halfW + ePt[0] * iz;
      const hy = halfH - ePt[1] * iz;
      const hr = Math.max(4, Math.min(38, 0.16 * iz));
      ctx.fillStyle = '#140c14';
      ctx.strokeStyle = '#fca5a5';
      ctx.lineWidth = 1.6;
      ctx.beginPath(); ctx.ellipse(hx, hy, hr * 0.78, hr, 0, 0, Math.PI * 2); ctx.fill(); ctx.stroke();
      // Luminous eyes
      ctx.fillStyle = '#fef08a';
      const er = Math.max(1.5, hr * 0.16);
      ctx.fillRect(hx - hr * 0.34 - er * 0.5, hy - hr * 0.18 - er * 0.5, er, er);
      ctx.fillRect(hx + hr * 0.34 - er * 0.5, hy - hr * 0.18 - er * 0.5, er, er);
      // Grinning arc
      ctx.strokeStyle = '#ffffff';
      ctx.lineWidth = Math.max(1.2, hr * 0.08);
      ctx.beginPath(); ctx.arc(hx, hy + hr * 0.12, hr * 0.44, 0.15 * Math.PI, 0.85 * Math.PI); ctx.stroke();
    }

    // Floating dust-mote velocity points
    ctx.fillStyle = 'rgba(254, 215, 170, 0.52)';
    for (let i = 0; i < DUST; i++) {
      const px = dxArr[i] + Math.sin(t * 0.8 + i) * 0.08;
      const py = dyArr[i] + Math.cos(t * 0.6 + i * 0.7) * 0.06;
      toCam(px, py, dzArr[i], ePt);
      if (ePt[2] < Z_NEAR) continue;
      const iz = fov / ePt[2];
      const sx = halfW + ePt[0] * iz, sy = halfH - ePt[1] * iz;
      if (sx < 0 || sx > w || sy < 0 || sy > h) continue;
      const ps = Math.max(1.2, Math.min(3.4, iz * 0.009));
      ctx.fillRect(sx, sy, ps, ps);
    }

    if (mPtr !== null) {
      ctx.strokeStyle = 'rgba(252,165,165,0.45)';
      ctx.lineWidth = 2;
      ctx.beginPath(); ctx.arc(mOx, mOy, 38, 0, Math.PI * 2); ctx.stroke();
      const mdx = Math.max(-34, Math.min(34, mCx - mOx));
      const mdy = Math.max(-34, Math.min(34, mCy - mOy));
      ctx.fillStyle = 'rgba(239,68,68,0.72)';
      ctx.beginPath(); ctx.arc(mOx + mdx, mOy + mdy, 15, 0, Math.PI * 2); ctx.fill();
    }

    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);
})();
</script>
</body>
</html>
        """.trimIndent()
    )
}

object PointscapeEngine {
    fun buildGameGeneratorSystemPrompt(engineType: GameEngineType, isEdit: Boolean): String {
        val modeNote = if (isEdit) "Refine the existing HTML5 game while preserving working features." else "Generate a new complete, playable standalone HTML5 game."
        return """
            You are a senior mobile game engine engineer inside AIO Mobile.
            $modeNote Use ${engineType.label}.
            CRITICAL RENDERING & PERFORMANCE RULES:
            - Zero Three.js, zero heavy external CDN libraries, zero texture image downloads. Use pure hardware-accelerated 2D HTML5 Canvas (`getContext('2d', { alpha: false })`).
            - Translate camera coordinates BEFORE rotating (`dx = x - cam.x; dz = z - cam.z; rx = dx*cosY - dz*sinY; rz = dx*sinY + dz*cosY;`) so turning never spins the world behind the camera.
            - ALWAYS clip 3D quads and line segments against a near plane (`zNear = 0.14`) so walls, floors, and ceilings never vanish into a black screen when close.
            - Sync canvas size dynamically with `ResizeObserver` + non-zero `getBoundingClientRect()` fallback, and cap `devicePixelRatio` at `1.5` (auto-dropping to `1.0` if FPS < 40).
            - For PointFlow / Pointscape scenes: build 3D geometry from corner points, connected quads/wireframes, typed-array `start + momentum` velocity point fields, pluggable math surface layers, and dynamic proximity child points.
            - Batch repeated canvas strokes/points, avoid per-frame allocations (`map`/`filter`/`createLinearGradient`), and avoid touching DOM `.textContent` every frame.
            - Support dual-zone touch (left drag move, right drag look), `window.__aioStickX`/`__aioStickY`, and WASD/Arrow keys. Emit `console.debug('__AIO_FPS__:' + fps)` every ~700ms.
            - Return ONLY clean, self-contained HTML wrapped in ```aio-ark ... ``` markdown fences.
        """.trimIndent()
    }
}
