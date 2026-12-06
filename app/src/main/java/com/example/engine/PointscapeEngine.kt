package com.example.engine

import org.json.JSONArray
import org.json.JSONObject

enum class GameEngineType(val id: String, val label: String) {
    POINTSCAPE("pointscape", "Pointscape 2D→3D Canvas Renderer"),
    CANVAS_2D("canvas_2d", "Classic 2D HTML Canvas"),
    THREE_D("three_d", "WebGL Point Cloud Engine")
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
        description = "Realistic furnished room with First-Person camera, visible interactive hands, and dynamic wall proximity detection.",
        engineType = GameEngineType.POINTSCAPE,
        htmlContent = """
        <!DOCTYPE html>
        <html lang="en">
        <head>
            <meta charset="UTF-8">
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
            <title>PointFlow: Surface Field Room</title>
            <style>
                * { box-sizing: border-box; user-select: none; -webkit-user-select: none; }
                body, html { margin: 0; padding: 0; width: 100%; height: 100%; overflow: hidden; background: #07080a; font-family: monospace; color: #e2e8f0; }
                canvas { display: block; width: 100%; height: 100%; touch-action: none; }
                #hud { position: absolute; top: 12px; left: 12px; right: 12px; display: flex; justify-content: space-between; pointer-events: none; z-index: 10; font-size: 11px; letter-spacing: 0.5px; text-shadow: 0 1px 3px rgba(0,0,0,0.8); }
                .hud-box { background: rgba(10,12,18,0.85); border: 1px solid rgba(255,255,255,0.15); padding: 8px 12px; border-radius: 4px; backdrop-filter: blur(4px); }
                #controls-hint { position: absolute; bottom: 12px; left: 50%; transform: translateX(-50%); background: rgba(10,12,18,0.85); border: 1px solid rgba(255,255,255,0.15); padding: 8px 16px; border-radius: 4px; font-size: 11px; text-align: center; pointer-events: none; z-index: 10; }
                #lab-btn { position: absolute; top: 12px; right: 12px; background: #3b82f6; color: white; border: none; padding: 8px 14px; border-radius: 4px; font-weight: bold; cursor: pointer; font-family: monospace; z-index: 20; pointer-events: auto; }
            </style>
        </head>
        <body>
            <div id="hud">
                <div class="hud-box">
                    <strong>POINTFLOW</strong><br/>
                    SURFACE FIELD / EXPERIMENT 001
                </div>
                <div class="hud-box" id="stats">
                    FPS: 60 | POINTS: 482 | MODE: FIELD
                </div>
            </div>
            <div id="controls-hint">
                WASD / DRAG · MOVE & LOOK &nbsp;|&nbsp; E · INTERACT &nbsp;|&nbsp; POINT LAB · MATH LAYERS
            </div>
            <button id="lab-btn" onclick="toggleLab()">POINT LAB</button>
            <canvas id="viewCanvas"></canvas>

            <script>
                const canvas = document.getElementById('viewCanvas');
                const ctx = canvas.getContext('2d');
                let width = canvas.width = window.innerWidth;
                let height = canvas.height = window.innerHeight;

                window.addEventListener('resize', () => {
                    width = canvas.width = window.innerWidth;
                    height = canvas.height = window.innerHeight;
                });

                // Camera & Player State
                const cam = { x: 0, y: 1.6, z: -2.5, pitch: 0, yaw: 0 };
                let handLift = 0.0; // Hands rise when close to wall

                // Corner Points for connected 3D geometry (Zero Textures, Zero Shaders, Pure Connected Points)
                const roomPoints = [
                    // Room Box Corners (x, y, z)
                    { x: -3, y: 0, z: -3 }, { x: 3, y: 0, z: -3 }, { x: 3, y: 3, z: -3 }, { x: -3, y: 3, z: -3 },
                    { x: -3, y: 0, z: 5 },  { x: 3, y: 0, z: 5 },  { x: 3, y: 3, z: 5 },  { x: -3, y: 3, z: 5 },
                    // Sofa points
                    { x: -1.8, y: 0, z: 1.0 }, { x: 1.8, y: 0, z: 1.0 }, { x: 1.8, y: 1.1, z: 1.8 }, { x: -1.8, y: 1.1, z: 1.8 },
                    // Coffee Table
                    { x: -0.9, y: 0, z: 0.2 }, { x: 0.9, y: 0, z: 0.2 }, { x: 0.9, y: 0.5, z: 1.1 }, { x: -0.9, y: 0.5, z: 1.1 }
                ];

                const edges = [
                    [0,1],[1,2],[2,3],[3,0], [4,5],[5,6],[6,7],[7,4], [0,4],[1,5],[2,6],[3,7],
                    [8,9],[9,10],[10,11],[11,8], [12,13],[13,14],[14,15],[15,12]
                ];

                // Pluggable Math Surface Layers (start + momentum + math oscillation)
                let mathLayerMode = 0; // 0: standard grid, 1: b/w edge flip, 2: pulsing noise
                function evaluateSurfaceMath(nx, ny, distance, time) {
                    if (mathLayerMode === 1) {
                        const val = Math.sin(nx * 12 + time * 3) * Math.cos(ny * 12 + time * 2);
                        return val > 0 ? '#1e293b' : '#334155';
                    } else if (mathLayerMode === 2) {
                        const pulse = Math.floor((nx + ny + time * 2) * 6) % 2;
                        return pulse === 0 ? '#0f172a' : '#1e3a8a';
                    }
                    const shade = Math.floor(180 - distance * 22);
                    return "rgb(" + shade + ", " + (shade + 10) + ", " + (shade + 30) + ")";
                }

                function project(x, y, z) {
                    const cosY = Math.cos(cam.yaw), sinY = Math.sin(cam.yaw);
                    const rx = x * cosY - z * sinY;
                    const rz = x * sinY + z * cosY;
                    const dx = rx - cam.x;
                    const dy = y - cam.y;
                    const dz = rz - cam.z;

                    const cosP = Math.cos(cam.pitch), sinP = Math.sin(cam.pitch);
                    const py = dy * cosP - dz * sinP;
                    const pz = dy * sinP + dz * cosP;

                    if (pz <= 0.1) return null;
                    const fov = width * 0.9;
                    return {
                        x: width / 2 + (dx / pz) * fov,
                        y: height / 2 - (py / pz) * fov,
                        scale: fov / pz,
                        depth: pz
                    };
                }

                // Touch / Mouse Look handling
                let isDragging = false;
                let lastX = 0, lastY = 0;
                window.addEventListener('pointerdown', e => { isDragging = true; lastX = e.clientX; lastY = e.clientY; });
                window.addEventListener('pointermove', e => {
                    if (!isDragging) return;
                    const dx = e.clientX - lastX;
                    const dy = e.clientY - lastY;
                    cam.yaw += dx * 0.003;
                    cam.pitch = Math.max(-1.2, Math.min(1.2, cam.pitch - dy * 0.003));
                    lastX = e.clientX; lastY = e.clientY;
                });
                window.addEventListener('pointerup', () => { isDragging = false; });

                const keys = {};
                window.addEventListener('keydown', e => { keys[e.key.toLowerCase()] = true; });
                window.addEventListener('keyup', e => { keys[e.key.toLowerCase()] = false; });

                function updatePlayer(dt) {
                    const speed = 3.5 * dt;
                    const cos = Math.cos(cam.yaw), sin = Math.sin(cam.yaw);
                    if (keys['w'] || keys['arrowup']) { cam.x += sin * speed; cam.z += cos * speed; }
                    if (keys['s'] || keys['arrowdown']) { cam.x -= sin * speed; cam.z -= cos * speed; }
                    if (keys['a'] || keys['arrowleft']) { cam.x -= cos * speed; cam.z += sin * speed; }
                    if (keys['d'] || keys['arrowright']) { cam.x += cos * speed; cam.z -= sin * speed; }

                    // Boundary clamp
                    cam.x = Math.max(-2.6, Math.min(2.6, cam.x));
                    cam.z = Math.max(-2.6, Math.min(4.5, cam.z));

                    // Proximity check to front wall (z = 5) -> hands rise and touch it
                    const distToWall = 5.0 - cam.z;
                    if (distToWall < 1.2) {
                        handLift = Math.min(1.0, handLift + dt * 4.0);
                    } else {
                        handLift = Math.max(0.0, handLift - dt * 4.0);
                    }
                }

                let lastTime = performance.now();
                let frameCount = 0;
                let lastFpsUpdate = lastTime;

                function render(now) {
                    const dt = Math.min(0.05, (now - lastTime) / 1000);
                    lastTime = now;
                    frameCount++;
                    if (now - lastFpsUpdate >= 1000) {
                        document.getElementById('stats').innerText = "FPS: " + frameCount + " | POINTS: " + roomPoints.length + " | MODE: FIELD";
                        frameCount = 0;
                        lastFpsUpdate = now;
                    }

                    updatePlayer(dt);

                    ctx.fillStyle = '#0b0f19';
                    ctx.fillRect(0, 0, width, height);

                    // Sort edges by average depth
                    const renderedEdges = edges.map(([i1, i2]) => {
                        const p1 = roomPoints[i1];
                        const p2 = roomPoints[i2];
                        const sp1 = project(p1.x, p1.y, p1.z);
                        const sp2 = project(p2.x, p2.y, p2.z);
                        if (!sp1 || !sp2) return null;
                        return { sp1, sp2, depth: (sp1.depth + sp2.depth) / 2 };
                    }).filter(Boolean).sort((a, b) => b.depth - a.depth);

                    // Draw connected 3D geometry lines (Points / Wireframe / Math Surface)
                    ctx.lineWidth = 2;
                    renderedEdges.forEach((re, idx) => {
                        ctx.strokeStyle = evaluateSurfaceMath(idx * 0.1, re.depth * 0.05, re.depth, now * 0.001);
                        ctx.beginPath();
                        ctx.moveTo(re.sp1.x, re.sp1.y);
                        ctx.lineTo(re.sp2.x, re.sp2.y);
                        ctx.stroke();
                    });

                    // Draw corner points
                    roomPoints.forEach(pt => {
                        const sp = project(pt.x, pt.y, pt.z);
                        if (sp && sp.scale > 0) {
                            ctx.fillStyle = '#38bdf8';
                            ctx.beginPath();
                            ctx.arc(sp.x, sp.y, Math.max(2, 4 * sp.scale * 0.3), 0, Math.PI * 2);
                            ctx.fill();
                        }
                    });

                    // Render First-Person Interactive Hands at bottom of screen (responding to handLift proximity)
                    ctx.save();
                    const handYOffset = height - (80 + handLift * 120);
                    ctx.fillStyle = '#fbcfe8'; // Skin tone point clusters
                    ctx.strokeStyle = '#db2777';
                    ctx.lineWidth = 3;

                    // Left Hand
                    ctx.beginPath();
                    ctx.arc(width * 0.3, handYOffset, 36, 0, Math.PI * 2);
                    ctx.fill(); ctx.stroke();

                    // Right Hand
                    ctx.beginPath();
                    ctx.arc(width * 0.7, handYOffset, 36, 0, Math.PI * 2);
                    ctx.fill(); ctx.stroke();
                    ctx.restore();

                    requestAnimationFrame(render);
                }

                function toggleLab() {
                    mathLayerMode = (mathLayerMode + 1) % 3;
                    const modes = ['FIELD', 'BIT_FLIP', 'PULSE_WAVE'];
                    document.getElementById('lab-btn').innerText = "LAB: " + modes[mathLayerMode];
                }

                requestAnimationFrame(render);
            </script>
        </body>
        </html>
        """.trimIndent()
    ),
    POINTSCAPE_PT_HORROR(
        id = "pointscape_pt",
        title = "The Corridor: Loop 0 (P.T. Horror)",
        description = "Original looping-hallway horror featuring the ~2.4m grinning entity, audio tape recorders, and shifting math geometry.",
        engineType = GameEngineType.POINTSCAPE,
        htmlContent = """
        <!DOCTYPE html>
        <html lang="en">
        <head>
            <meta charset="UTF-8">
            <meta name="viewport" content="width=device-width, initial-scale=1.0">
            <title>The Corridor: Loop 0</title>
            <style>
                body, html { margin: 0; padding: 0; width: 100%; height: 100%; overflow: hidden; background: #020305; font-family: monospace; color: #cbd5e1; }
                canvas { display: block; width: 100%; height: 100%; touch-action: none; }
                #overlay { position: absolute; bottom: 20px; left: 50%; transform: translateX(-50%); background: rgba(0,0,0,0.85); border: 1px solid rgba(239,68,68,0.4); padding: 10px 20px; border-radius: 4px; text-align: center; font-size: 12px; color: #fca5a5; }
            </style>
        </head>
        <body>
            <div id="overlay">LOOP 0 &nbsp;|&nbsp; FIND THE RADIO &nbsp;|&nbsp; DO NOT TURN AROUND</div>
            <canvas id="c"></canvas>
            <script>
                const canvas = document.getElementById('c');
                const ctx = canvas.getContext('2d');
                let w = canvas.width = window.innerWidth;
                let h = canvas.height = window.innerHeight;
                window.addEventListener('resize', () => { w = canvas.width = window.innerWidth; h = canvas.height = window.innerHeight; });

                const cam = { x: 0, y: 1.6, z: -4, pitch: 0, yaw: 0 };
                let entityZ = 12.0;
                let horrorPulse = 0;

                const hallPoints = [
                    { x: -1.5, y: 0, z: -5 }, { x: 1.5, y: 0, z: -5 }, { x: 1.5, y: 3, z: -5 }, { x: -1.5, y: 3, z: -5 },
                    { x: -1.5, y: 0, z: 15 }, { x: 1.5, y: 0, z: 15 }, { x: 1.5, y: 3, z: 15 }, { x: -1.5, y: 3, z: 15 }
                ];
                const hallEdges = [[0,1],[1,2],[2,3],[3,0], [4,5],[5,6],[6,7],[7,4], [0,4],[1,5],[2,6],[3,7]];

                function project(x, y, z) {
                    const cosY = Math.cos(cam.yaw), sinY = Math.sin(cam.yaw);
                    const rx = x * cosY - z * sinY;
                    const rz = x * sinY + z * cosY;
                    const dx = rx - cam.x, dy = y - cam.y, dz = rz - cam.z;
                    if (dz <= 0.1) return null;
                    const fov = w * 0.95;
                    return { x: w/2 + (dx/dz)*fov, y: h/2 - (dy/dz)*fov, scale: fov/dz };
                }

                let dragging = false, lx = 0, ly = 0;
                window.addEventListener('pointerdown', e => { dragging = true; lx = e.clientX; ly = e.clientY; });
                window.addEventListener('pointermove', e => {
                    if (!dragging) return;
                    cam.yaw += (e.clientX - lx) * 0.003;
                    lx = e.clientX; ly = e.clientY;
                });
                window.addEventListener('pointerup', () => { dragging = false; });

                let keys = {};
                window.addEventListener('keydown', e => { keys[e.key.toLowerCase()] = true; });
                window.addEventListener('keyup', e => { keys[e.key.toLowerCase()] = false; });

                function loop(now) {
                    const speed = 0.04;
                    if (keys['w']) cam.z += speed;
                    if (keys['s']) cam.z -= speed;
                    if (keys['a']) cam.x -= speed;
                    if (keys['d']) cam.x += speed;

                    entityZ = Math.max(2.5, entityZ - 0.003);
                    horrorPulse = Math.sin(now * 0.008) * 0.3 + 0.7;

                    ctx.fillStyle = '#050305';
                    ctx.fillRect(0, 0, w, h);

                    hallEdges.forEach(([i1, i2]) => {
                        const p1 = hallPoints[i1], p2 = hallPoints[i2];
                        const sp1 = project(p1.x, p1.y, p1.z), sp2 = project(p2.x, p2.y, p2.z);
                        if (!sp1 || !sp2) return;
                        ctx.strokeStyle = '#1e1b29';
                        ctx.lineWidth = 3;
                        ctx.beginPath(); ctx.moveTo(sp1.x, sp1.y); ctx.lineTo(sp2.x, sp2.y); ctx.stroke();
                    });

                    // Render ~2.4m Grinning Entity (~ tall corner points connected)
                    const eSp = project(0, 2.2, entityZ);
                    if (eSp) {
                        ctx.fillStyle = "rgba(239, 68, 68, " + horrorPulse + ")";
                        ctx.beginPath();
                        ctx.arc(eSp.x, eSp.y, Math.max(10, 40 * eSp.scale), 0, Math.PI * 2);
                        ctx.fill();
                        ctx.fillStyle = '#ffffff';
                        ctx.font = 'bold 16px monospace';
                        ctx.fillText("~2.4m GAUNT ENTITY", eSp.x - 70, eSp.y - 50);
                    }

                    requestAnimationFrame(loop);
                }
                requestAnimationFrame(loop);
            </script>
        </body>
        </html>
        """.trimIndent()
    )
}

object PointscapeEngine {
    fun buildGameGeneratorSystemPrompt(engineType: GameEngineType, isEdit: Boolean): String {
        return """
            You are the senior game engine architect inside AIO Mobile v2.
            Your task is to generate a fully playable, standalone HTML5 game using the ${engineType.label}.
            CRITICAL RULES:
            - ZERO Three.js, ZERO WebGL heavy libraries, ZERO external CDN dependencies. Everything must run lightning-fast on mobile phones via pure 2D HTML5 Canvas (`getContext('2d')`).
            - For Pointscape: recreate 3D geometry purely via corner points and connected wireframes/math surfaces (`start + momentum` + pluggable math layers + proximity child points). No raytracing shaders, no heavy texture maps.
            - Include smooth FPS camera, touch/mouse drag look, WASD movement, interactive triggers, and responsive HUD overlays.
            - Return ONLY clean, self-contained HTML code wrapped in ```aio-ark ... ``` markdown fences.
        """.trimIndent()
    }
}
