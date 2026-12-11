package com.example.engine

/**
 * Publishable flagship starter projects for Ark Studio.
 * Each starter is authored as clean, modular multi-file TypeScript using the offline
 * `@aio` SDK packages so users can play immediately AND iteratively expand individual modules
 * (missions, districts, vehicles, weapons, audio, HUD) with AI.
 */
object ArkFlagshipTemplates {

    const val GRAND_METRO_TITLE = "Grand Metro: City Sandbox"

    val GRAND_METRO_CONFIG_TS: String = """
export interface CarSpec {
  kind: string;
  color: string;
  trim: string;
  length: number;
  width: number;
  accel: number;
  maxSpeed: number;
  turnRate: number;
  grip: number;
}

export const GAME_ID = 'grand_metro_v1';
export const WORLD_SEED = 4077;
export const CITY_COLS = 6;
export const CITY_ROWS = 6;
export const BLOCK_SIZE = 320;
export const ROAD_WIDTH = 132;
export const TRAFFIC_COUNT = 12;
export const PED_COUNT = 22;
export const MAX_SKIDS = 240;

export const CAR_SPECS: CarSpec[] = [
  { kind: 'Apex GT', color: '#E11D48', trim: '#0F172A', length: 46, width: 22, accel: 610, maxSpeed: 540, turnRate: 3.3, grip: 6.4 },
  { kind: 'Vortex Coupe', color: '#2563EB', trim: '#1E293B', length: 44, width: 21, accel: 560, maxSpeed: 500, turnRate: 3.1, grip: 6.0 },
  { kind: 'Metro Taxi', color: '#EAB308', trim: '#18181B', length: 44, width: 21, accel: 500, maxSpeed: 445, turnRate: 3.0, grip: 6.2 },
  { kind: 'Emerald Muscle', color: '#10B981', trim: '#090D16', length: 48, width: 23, accel: 620, maxSpeed: 515, turnRate: 2.9, grip: 5.2 },
  { kind: 'Obsidian SUV', color: '#475569', trim: '#0B0F19', length: 50, width: 24, accel: 460, maxSpeed: 420, turnRate: 2.6, grip: 6.6 },
  { kind: 'Sunset Drift', color: '#F97316', trim: '#111827', length: 45, width: 22, accel: 590, maxSpeed: 525, turnRate: 3.4, grip: 4.8 }
];

export const POLICE_SPEC: CarSpec = {
  kind: 'Metro Interceptor',
  color: '#0F172A',
  trim: '#F8FAFC',
  length: 48,
  width: 22,
  accel: 640,
  maxSpeed: 555,
  turnRate: 3.35,
  grip: 6.6
};

export const DISTRICT_NAMES: string[] = [
  'Northgate Heights', 'Civic Plaza', 'Harbor View',
  'Midtown Exchange', 'Central Park', 'Marina Bay',
  'Southside Docks', 'Neon Row', 'Sunset Strip'
];

export function districtAt(x: number, y: number, worldW: number, worldH: number): string {
  const cx: number = Math.min(2, Math.max(0, Math.floor((x / worldW) * 3)));
  const cy: number = Math.min(2, Math.max(0, Math.floor((y / worldH) * 3)));
  return DISTRICT_NAMES[cy * 3 + cx] || 'Downtown';
}
    """.trimIndent()

    val GRAND_METRO_ENTITIES_TS: String = """
import { createVehicle, stepVehicle, resolveCircleRect } from '@aio/physics';
import { getRoadWaypoint } from '@aio/world';
import { clamp } from '@aio/motion';
import { CAR_SPECS, POLICE_SPEC, TRAFFIC_COUNT, PED_COUNT } from './config';

export interface SkidMark {
  x1: number;
  y1: number;
  x2: number;
  y2: number;
  alpha: number;
}

export interface MissionTarget {
  x: number;
  y: number;
  title: string;
  reward: number;
  timer: number;
  maxTimer: number;
  kind: string;
}

export interface PickupItem {
  x: number;
  y: number;
  kind: string;
  alive: boolean;
  respawn: number;
}

export interface PedEntity {
  x: number;
  y: number;
  vx: number;
  vy: number;
  r: number;
  angle: number;
  shirt: string;
  panicTimer: number;
  alive: boolean;
}

interface CityLike {
  cols: number;
  rows: number;
  cell: number;
  roadW: number;
  width: number;
  height: number;
  grid: { queryCircle: (x: number, y: number, r: number) => Array<{ x: number; y: number; w: number; h: number }> };
}

interface VehicleLike {
  x: number;
  y: number;
  vx: number;
  vy: number;
  angle: number;
  length: number;
  width: number;
  r: number;
  speed: number;
  color: string;
  trim: string;
  kind: string;
  hp: number;
  maxHp: number;
  drifting: boolean;
  occupied: boolean;
  siren: boolean;
  isPolice?: boolean;
  aiCol?: number;
  aiRow?: number;
  aiTargetX?: number;
  aiTargetY?: number;
}

export function spawnTraffic(city: CityLike): VehicleLike[] {
  const list: VehicleLike[] = [];
  // Hero parked sports car right beside spawn
  const start = getRoadWaypoint(city, 2, 2);
  const heroSpec = CAR_SPECS[0];
  list.push(createVehicle({
    x: start.x + 28,
    y: start.y - 36,
    angle: 0,
    kind: heroSpec.kind,
    color: heroSpec.color,
    trim: heroSpec.trim,
    length: heroSpec.length,
    width: heroSpec.width,
    accel: heroSpec.accel,
    maxSpeed: heroSpec.maxSpeed,
    turnRate: heroSpec.turnRate,
    grip: heroSpec.grip,
    isPolice: false
  }));

  for (let i = 0; i < TRAFFIC_COUNT; i++) {
    const col: number = (i * 2 + 1) % (city.cols + 1);
    const row: number = Math.floor((i * 3) / (city.cols + 1)) % (city.rows + 1);
    const wp = getRoadWaypoint(city, col, row);
    const spec = CAR_SPECS[(i + 1) % CAR_SPECS.length];
    const nextCol: number = (col + 1) % (city.cols + 1);
    const nextWp = getRoadWaypoint(city, nextCol, row);
    list.push(createVehicle({
      x: wp.x + 18,
      y: wp.y + 18,
      angle: Math.atan2(nextWp.y - wp.y, nextWp.x - wp.x),
      kind: spec.kind,
      color: spec.color,
      trim: spec.trim,
      length: spec.length,
      width: spec.width,
      accel: spec.accel,
      maxSpeed: spec.maxSpeed,
      turnRate: spec.turnRate,
      grip: spec.grip,
      isPolice: false,
      aiCol: nextCol,
      aiRow: row,
      aiTargetX: nextWp.x + 18,
      aiTargetY: nextWp.y + 18
    }));
  }
  return list;
}

export function spawnPoliceUnit(city: CityLike, px: number, py: number): VehicleLike {
  let bestWp = getRoadWaypoint(city, 0, 0);
  let bestScore: number = 1e9;
  for (let c = 0; c <= city.cols; c++) {
    for (let r = 0; r <= city.rows; r++) {
      const wp = getRoadWaypoint(city, c, r);
      const d: number = Math.hypot(wp.x - px, wp.y - py);
      if (d > 520 && d < bestScore) {
        bestScore = d;
        bestWp = wp;
      }
    }
  }
  return createVehicle({
    x: bestWp.x,
    y: bestWp.y,
    angle: Math.atan2(py - bestWp.y, px - bestWp.x),
    kind: POLICE_SPEC.kind,
    color: POLICE_SPEC.color,
    trim: POLICE_SPEC.trim,
    length: POLICE_SPEC.length,
    width: POLICE_SPEC.width,
    accel: POLICE_SPEC.accel,
    maxSpeed: POLICE_SPEC.maxSpeed,
    turnRate: POLICE_SPEC.turnRate,
    grip: POLICE_SPEC.grip,
    siren: true,
    isPolice: true
  });
}

export function spawnPedestrians(city: CityLike): PedEntity[] {
  const shirts: string[] = ['#F8FAFC', '#38BDF8', '#FB7185', '#FBBF24', '#A78BFA', '#34D399'];
  const peds: PedEntity[] = [];
  for (let i = 0; i < PED_COUNT; i++) {
    const col: number = i % city.cols;
    const row: number = Math.floor(i / city.cols) % city.rows;
    const bx: number = city.roadW + col * city.cell + 14 + (i % 3) * 80;
    const by: number = city.roadW + row * city.cell + 12;
    const ang: number = (i % 4) * (Math.PI * 0.5);
    peds.push({
      x: bx, y: by, vx: 0, vy: 0, r: 7,
      angle: ang,
      shirt: shirts[i % shirts.length],
      panicTimer: 0,
      alive: true
    });
  }
  return peds;
}

export function spawnPickups(city: CityLike): PickupItem[] {
  const items: PickupItem[] = [];
  const kinds: string[] = ['cash', 'nitro', 'repair', 'cash', 'cash', 'nitro'];
  for (let i = 0; i < kinds.length; i++) {
    const wp = getRoadWaypoint(city, (i * 2) % city.cols, (i + 1) % city.rows);
    items.push({
      x: wp.x + 48,
      y: wp.y + 48,
      kind: kinds[i],
      alive: true,
      respawn: 0
    });
  }
  return items;
}

export function createNextMission(city: CityLike, fromX: number, fromY: number, count: number): MissionTarget {
  const titles: string[] = [
    'VIP Express Drop-off',
    'Courier Cash Pickup',
    'Harbor Time Trial',
    'Downtown Drift Check',
    'Syndicate Supply Run'
  ];
  let best = getRoadWaypoint(city, 4, 4);
  for (let tries = 0; tries < 10; tries++) {
    const c: number = Math.floor(Math.random() * (city.cols + 1));
    const r: number = Math.floor(Math.random() * (city.rows + 1));
    const wp = getRoadWaypoint(city, c, r);
    if (Math.hypot(wp.x - fromX, wp.y - fromY) > 650) {
      best = wp;
      break;
    }
  }
  const dist: number = Math.hypot(best.x - fromX, best.y - fromY);
  const maxT: number = clamp(Math.round(dist / 95) + 18, 22, 55);
  return {
    x: best.x,
    y: best.y,
    title: titles[count % titles.length],
    reward: 350 + count * 125,
    timer: maxT,
    maxTimer: maxT,
    kind: count % 2 === 0 ? 'delivery' : 'checkpoint'
  };
}

export function normalizeAngle(a: number): number {
  let r: number = a;
  while (r > Math.PI) r -= Math.PI * 2;
  while (r < -Math.PI) r += Math.PI * 2;
  return r;
}

export function stepAiVehicle(v: VehicleLike, city: CityLike, targetX: number, targetY: number, chase: boolean, dt: number): void {
  let tx: number = targetX;
  let ty: number = targetY;
  if (!chase) {
    if (v.aiTargetX === undefined || v.aiTargetY === undefined) return;
    tx = v.aiTargetX;
    ty = v.aiTargetY;
    if (Math.hypot(tx - v.x, ty - v.y) < 75) {
      let nc: number = v.aiCol || 0;
      let nr: number = v.aiRow || 0;
      const dir: number = Math.floor(Math.random() * 4);
      if (dir === 0 && nc < city.cols) nc++;
      else if (dir === 1 && nc > 0) nc--;
      else if (dir === 2 && nr < city.rows) nr++;
      else if (dir === 3 && nr > 0) nr--;
      else nc = (nc + 1) % (city.cols + 1);
      const wp = getRoadWaypoint(city, nc, nr);
      v.aiCol = nc;
      v.aiRow = nr;
      v.aiTargetX = wp.x + 18;
      v.aiTargetY = wp.y + 18;
    }
  }
  const desired: number = Math.atan2(ty - v.y, tx - v.x);
  const diff: number = normalizeAngle(desired - v.angle);
  const steer: number = clamp(diff * 2.1, -1, 1);
  const throttle: number = chase ? (Math.abs(diff) > 1.7 ? -0.45 : 0.88) : (Math.abs(diff) > 0.9 ? 0.25 : 0.42);
  stepVehicle(v, { throttle: throttle, steer: steer, handbrake: false, boost: false }, dt);
  v.x = clamp(v.x, 32, city.width - 32);
  v.y = clamp(v.y, 32, city.height - 32);
  const near = city.grid.queryCircle(v.x, v.y, v.r + 12);
  for (let i = 0; i < near.length; i++) {
    resolveCircleRect(v, near[i], 0.25);
  }
}

export function drawVehicle(ctx: CanvasRenderingContext2D, v: VehicleLike, elapsed: number, isNight: boolean): void {
  ctx.save();
  ctx.translate(v.x, v.y);
  ctx.rotate(v.angle);
  const hl: number = v.length * 0.5;
  const hw: number = v.width * 0.5;

  // Fast dual-pass headlight cones at dusk/night (avoids per-frame gradient allocation)
  if (isNight && (v.occupied || v.isPolice || v.speed > 15)) {
    ctx.fillStyle = 'rgba(254, 249, 195, 0.13)';
    ctx.beginPath();
    ctx.moveTo(hl, -hw + 2);
    ctx.lineTo(hl + 148, -hw - 36);
    ctx.lineTo(hl + 148, hw + 36);
    ctx.lineTo(hl, hw - 2);
    ctx.closePath();
    ctx.fill();
    ctx.fillStyle = 'rgba(254, 249, 195, 0.18)';
    ctx.beginPath();
    ctx.moveTo(hl, -hw + 3);
    ctx.lineTo(hl + 72, -hw - 16);
    ctx.lineTo(hl + 72, hw + 16);
    ctx.lineTo(hl, hw - 3);
    ctx.closePath();
    ctx.fill();
  }

  // Drop shadow
  ctx.fillStyle = 'rgba(0,0,0,0.42)';
  ctx.fillRect(-hl + 3, -hw + 5, v.length, v.width);

  // Chassis
  ctx.fillStyle = v.color;
  ctx.beginPath();
  if (ctx.roundRect) ctx.roundRect(-hl, -hw, v.length, v.width, 6);
  else ctx.rect(-hl, -hw, v.length, v.width);
  ctx.fill();
  ctx.strokeStyle = 'rgba(255,255,255,0.22)';
  ctx.lineWidth = 1;
  ctx.stroke();

  // Police white center doors
  if (v.isPolice) {
    ctx.fillStyle = '#F8FAFC';
    ctx.fillRect(-hl * 0.35, -hw + 1, v.length * 0.36, v.width - 2);
  }

  // Cabin glass
  ctx.fillStyle = v.isPolice ? '#1E293B' : v.trim;
  ctx.fillRect(-hl * 0.42, -hw + 3.5, v.length * 0.54, v.width - 7);
  // Windshield sheen
  ctx.fillStyle = 'rgba(186, 230, 253, 0.32)';
  ctx.fillRect(hl * 0.04, -hw + 4.5, v.length * 0.14, v.width - 9);

  // Headlights & tail lights
  ctx.fillStyle = '#FEF08A';
  ctx.fillRect(hl - 2.5, -hw + 2.5, 2.5, 4.5);
  ctx.fillRect(hl - 2.5, hw - 7, 2.5, 4.5);
  ctx.fillStyle = v.drifting ? '#FF2E63' : '#B91C1C';
  ctx.fillRect(-hl, -hw + 2.5, 2.5, 4.5);
  ctx.fillRect(-hl, hw - 7, 2.5, 4.5);

  // Police lightbar
  if (v.isPolice && v.siren) {
    const flash: boolean = Math.floor(elapsed * 9) % 2 === 0;
    ctx.fillStyle = flash ? '#EF4444' : '#3B82F6';
    ctx.fillRect(-3, -hw + 4, 6, hw - 4);
    ctx.fillStyle = flash ? '#3B82F6' : '#EF4444';
    ctx.fillRect(-3, 0, 6, hw - 4);
    ctx.fillStyle = flash ? 'rgba(239,68,68,0.26)' : 'rgba(59,130,246,0.26)';
    ctx.beginPath(); ctx.arc(0, 0, 34, 0, Math.PI * 2); ctx.fill();
  }
  ctx.restore();
}
    """.trimIndent()

    val GRAND_METRO_HUD_TS: String = """
import { drawMinimap } from '@aio/game';
import { clamp } from '@aio/motion';

export interface HudSnapshot {
  width: number;
  height: number;
  cash: number;
  hp: number;
  nitro: number;
  wanted: number;
  missionsDone: number;
  speedMph: number;
  inCar: boolean;
  carName: string;
  carHp: number;
  nearCarPrompt: boolean;
  district: string;
  clockText: string;
  missionTitle: string;
  missionTimer: number;
  missionReward: number;
  missionDist: number;
  missionAngle: number;
  playerX: number;
  playerY: number;
  playerAngle: number;
  showFullMap: boolean;
  toastText: string;
  muted: boolean;
  cityRects: Array<{ x: number; y: number; w: number; h: number; color?: string }>;
  blips: Array<{ x: number; y: number; color: string; r?: number; pinToEdge?: boolean }>;
  worldW: number;
  worldH: number;
}

export function drawGrandMetroHud(ctx: CanvasRenderingContext2D, s: HudSnapshot): void {
  const w: number = s.width;
  const h: number = s.height;
  ctx.save();

  // Top-right GTA cash + wanted stars + clock
  ctx.textAlign = 'right';
  ctx.font = '700 20px -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.fillStyle = '#0B0D12';
  ctx.fillText('$' + s.cash.toLocaleString(), w - 13, 31);
  ctx.fillStyle = '#34D399';
  ctx.fillText('$' + s.cash.toLocaleString(), w - 14, 30);

  // Wanted stars (vector polygons — zero Unicode glyphs)
  for (let i = 0; i < 5; i++) {
    const cx: number = w - 14 - (4 - i) * 14 - 5;
    const cy: number = 44;
    const filled: boolean = i < s.wanted;
    ctx.beginPath();
    for (let p = 0; p < 10; p++) {
      const r: number = p % 2 === 0 ? 5.2 : 2.3;
      const a: number = -Math.PI * 0.5 + (p * Math.PI) / 5;
      const px: number = cx + Math.cos(a) * r;
      const py: number = cy + Math.sin(a) * r;
      if (p === 0) ctx.moveTo(px, py); else ctx.lineTo(px, py);
    }
    ctx.closePath();
    ctx.fillStyle = filled ? '#FACC15' : 'rgba(148, 163, 184, 0.28)';
    ctx.fill();
  }

  ctx.font = '600 11px -apple-system, sans-serif';
  ctx.fillStyle = 'rgba(226, 232, 240, 0.78)';
  ctx.fillText(s.district + ' · ' + s.clockText, w - 14, 67);

  // Health & Nitro compact bars under top-right
  const barW: number = 96;
  const barX: number = w - 14 - barW;
  ctx.fillStyle = 'rgba(15, 23, 42, 0.78)';
  ctx.fillRect(barX, 74, barW, 6);
  ctx.fillStyle = s.hp > 35 ? '#22C55E' : '#EF4444';
  ctx.fillRect(barX, 74, barW * clamp(s.hp / 100, 0, 1), 6);

  ctx.fillStyle = 'rgba(15, 23, 42, 0.78)';
  ctx.fillRect(barX, 83, barW, 5);
  ctx.fillStyle = '#38BDF8';
  ctx.fillRect(barX, 83, barW * clamp(s.nitro / 100, 0, 1), 5);

  // Top-left radar minimap
  const mapSize: number = Math.min(104, Math.max(82, Math.floor(Math.min(w, h) * 0.24)));
  drawMinimap(ctx, {
    x: 12,
    y: 12,
    size: mapSize,
    scale: 0.048,
    centerX: s.playerX,
    centerY: s.playerY,
    playerAngle: s.playerAngle,
    rects: s.cityRects,
    blips: s.blips,
    circular: false
  });

  // Compact mission pill under minimap
  const pillW: number = Math.min(200, w - 24);
  ctx.fillStyle = 'rgba(11, 14, 22, 0.80)';
  ctx.strokeStyle = 'rgba(250, 204, 21, 0.45)';
  ctx.lineWidth = 1;
  ctx.beginPath();
  if (ctx.roundRect) ctx.roundRect(12, mapSize + 20, pillW, 38, 10);
  else ctx.rect(12, mapSize + 20, pillW, 38);
  ctx.fill();
  ctx.stroke();

  ctx.textAlign = 'left';
  ctx.fillStyle = '#FACC15';
  ctx.font = '700 10px -apple-system, sans-serif';
  ctx.fillText(s.missionTitle.toUpperCase(), 21, mapSize + 35);
  ctx.fillStyle = 'rgba(226, 232, 240, 0.86)';
  ctx.font = '600 10px monospace';
  ctx.fillText(Math.round(s.missionDist) + 'm · ' + Math.ceil(s.missionTimer) + 's · +$' + s.missionReward, 21, mapSize + 50);

  // GPS direction arrow pointing toward active mission
  if (s.missionDist > 160) {
    ctx.save();
    const ar: number = Math.min(w, h) * 0.26;
    const ax: number = w * 0.5 + Math.cos(s.missionAngle) * ar;
    const ay: number = h * 0.5 + Math.sin(s.missionAngle) * ar;
    ctx.translate(ax, ay);
    ctx.rotate(s.missionAngle);
    ctx.fillStyle = 'rgba(250, 204, 21, 0.92)';
    ctx.beginPath();
    ctx.moveTo(10, 0);
    ctx.lineTo(-6, -6);
    ctx.lineTo(-3, 0);
    ctx.lineTo(-6, 6);
    ctx.closePath();
    ctx.fill();
    ctx.restore();
  }

  // Vehicle Speedometer (bottom-center-right above touch zone)
  if (s.inCar) {
    ctx.textAlign = 'right';
    ctx.fillStyle = 'rgba(248, 250, 252, 0.94)';
    ctx.font = '800 22px monospace';
    ctx.fillText(String(s.speedMph), w - 16, h - 28);
    ctx.font = '600 10px -apple-system, sans-serif';
    ctx.fillStyle = 'rgba(148, 163, 184, 0.85)';
    ctx.fillText('MPH · ' + s.carName, w - 16, h - 14);
  } else if (s.nearCarPrompt) {
    ctx.textAlign = 'center';
    ctx.fillStyle = 'rgba(15, 23, 42, 0.86)';
    ctx.beginPath();
    if (ctx.roundRect) ctx.roundRect(w * 0.5 - 78, h - 46, 156, 28, 999);
    else ctx.rect(w * 0.5 - 78, h - 46, 156, 28);
    ctx.fill();
    ctx.fillStyle = '#F8FAFC';
    ctx.font = '600 11px -apple-system, sans-serif';
    ctx.fillText('Press E / CAR to drive', w * 0.5, h - 28);
  }

  // Toast banner
  if (s.toastText) {
    ctx.textAlign = 'center';
    ctx.fillStyle = 'rgba(15, 23, 42, 0.88)';
    ctx.strokeStyle = 'rgba(91, 155, 255, 0.5)';
    ctx.beginPath();
    if (ctx.roundRect) ctx.roundRect(w * 0.5 - 115, 16, 230, 30, 999);
    else ctx.rect(w * 0.5 - 115, 16, 230, 30);
    ctx.fill();
    ctx.stroke();
    ctx.fillStyle = '#F8FAFC';
    ctx.font = '600 12px -apple-system, sans-serif';
    ctx.fillText(s.toastText, w * 0.5, 35);
  }

  // Full City Map Overlay (M key or Map button)
  if (s.showFullMap) {
    const pad: number = 28;
    const ms: number = Math.min(w - pad * 2, h - pad * 2);
    const mx: number = (w - ms) * 0.5;
    const my: number = (h - ms) * 0.5;
    ctx.fillStyle = 'rgba(6, 9, 16, 0.92)';
    ctx.strokeStyle = 'rgba(255,255,255,0.22)';
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    if (ctx.roundRect) ctx.roundRect(mx, my, ms, ms, 18);
    else ctx.rect(mx, my, ms, ms);
    ctx.fill();
    ctx.stroke();
    const sc: number = (ms - 24) / Math.max(s.worldW, s.worldH);
    const ox: number = mx + 12;
    const oy: number = my + 12;
    for (let i = 0; i < s.cityRects.length; i++) {
      const r = s.cityRects[i];
      ctx.fillStyle = r.color || '#334155';
      ctx.fillRect(ox + r.x * sc, oy + r.y * sc, r.w * sc, r.h * sc);
    }
    for (let j = 0; j < s.blips.length; j++) {
      const b = s.blips[j];
      ctx.fillStyle = b.color;
      ctx.beginPath();
      ctx.arc(ox + b.x * sc, oy + b.y * sc, (b.r || 3) + 1.5, 0, Math.PI * 2);
      ctx.fill();
    }
    ctx.fillStyle = '#FFFFFF';
    ctx.beginPath();
    ctx.arc(ox + s.playerX * sc, oy + s.playerY * sc, 5, 0, Math.PI * 2);
    ctx.fill();
    ctx.textAlign = 'center';
    ctx.font = '700 12px -apple-system, sans-serif';
    ctx.fillText('GRAND METRO MAP · PRESS M TO CLOSE', w * 0.5, my + 22);
  }

  ctx.restore();
}
    """.trimIndent()

    val GRAND_METRO_MAIN_TS: String = """
import { createStage, createInput, createCamera, loop, saveSlot, loadSlot } from '@aio/game';
import { stepVehicle, resolveCircleRect } from '@aio/physics';
import { createCityMap, drawCity25D, getRoadWaypoint } from '@aio/world';
import { createAudio, playSfx, setEngineRpm } from '@aio/audio';
import { createParticles, emitBurst, stepParticles, drawParticles, createScreenShake, triggerShake, drawDayNightOverlay } from '@aio/fx';
import { clamp, lerp } from '@aio/motion';
import { GAME_ID, WORLD_SEED, CITY_COLS, CITY_ROWS, BLOCK_SIZE, ROAD_WIDTH, MAX_SKIDS, districtAt } from './config';
import { spawnTraffic, spawnPoliceUnit, spawnPedestrians, spawnPickups, createNextMission, stepAiVehicle, drawVehicle, SkidMark } from './entities';
import { drawGrandMetroHud } from './hud';

const stage = createStage('gameCanvas', { fullscreen: true, maxDpr: 1.5 });
const input = createInput(stage.canvas);
const audio = createAudio();
const particles = createParticles(320);
const shake = createScreenShake();

const city = createCityMap({
  cols: CITY_COLS,
  rows: CITY_ROWS,
  blockSize: BLOCK_SIZE,
  roadWidth: ROAD_WIDTH,
  seed: WORLD_SEED
});

const cityRects = city.buildings.concat(city.parks).concat(city.waters);
const saved = loadSlot(GAME_ID, 'auto', { cash: 500, missionsDone: 0, timeOfDay: 16.5 });

const startWp = getRoadWaypoint(city, 2, 2);
const player = {
  x: startWp.x - 10,
  y: startWp.y - 36,
  vx: 0,
  vy: 0,
  r: 9,
  angle: 0,
  hp: 100,
  nitro: 100,
  cash: Number(saved.cash || 500),
  missionsDone: Number(saved.missionsDone || 0),
  wanted: 0,
  wantedCooldown: 0,
  carIndex: -1
};

const vehicles = spawnTraffic(city);
const peds = spawnPedestrians(city);
const pickups = spawnPickups(city);
const skids: SkidMark[] = [];
let mission = createNextMission(city, player.x, player.y, player.missionsDone);
let timeOfDay: number = Number(saved.timeOfDay || 16.5);
let showFullMap: boolean = false;
let toastText: string = 'Steal the red Apex GT (E / CAR)';
let toastTimer: number = 4.2;
let sirenTimer: number = 0;

const cam = createCamera(player.x, player.y, 0.92);

function notify(msg: string, dur: number = 2.6): void {
  toastText = msg;
  toastTimer = dur;
}

function persistProgress(): void {
  saveSlot(GAME_ID, 'auto', {
    cash: player.cash,
    missionsDone: player.missionsDone,
    timeOfDay: Number(timeOfDay.toFixed(2))
  });
}

function addWanted(level: number): void {
  player.wanted = Math.min(5, Math.max(player.wanted, level));
  player.wantedCooldown = 16;
  const activePolice: number = vehicles.filter((v) => v.isPolice).length;
  const desiredPolice: number = Math.min(3, player.wanted);
  if (activePolice < desiredPolice) {
    vehicles.push(spawnPoliceUnit(city, player.x, player.y));
  }
}

function findNearestCar(maxDist: number): number {
  let bestIdx: number = -1;
  let bestD: number = maxDist;
  for (let i = 0; i < vehicles.length; i++) {
    const d: number = Math.hypot(vehicles[i].x - player.x, vehicles[i].y - player.y);
    if (d < bestD) { bestD = d; bestIdx = i; }
  }
  return bestIdx;
}

// Start inside the parked sports car on quick tap of action or E
loop((dt: number, elapsed: number) => {
  const ctx = stage.ctx;
  const w: number = stage.width;
  const h: number = stage.height;

  timeOfDay = (timeOfDay + dt * 0.12) % 24;
  if (toastTimer > 0) {
    toastTimer -= dt;
    if (toastTimer <= 0) toastText = '';
  }

  if (input.consumePress('map')) showFullMap = !showFullMap;
  if (input.consumePress('horn') && player.carIndex >= 0) playSfx(audio, 'horn');

  // Enter / Exit Vehicle
  if (input.consumePress('interact')) {
    if (player.carIndex >= 0) {
      const car = vehicles[player.carIndex];
      car.occupied = false;
      player.x = car.x - Math.sin(car.angle) * 28;
      player.y = car.y + Math.cos(car.angle) * 28;
      player.vx = 0; player.vy = 0;
      player.carIndex = -1;
      playSfx(audio, 'door');
    } else {
      const idx: number = findNearestCar(62);
      if (idx >= 0) {
        player.carIndex = idx;
        vehicles[idx].occupied = true;
        playSfx(audio, 'door');
        notify('Driving ' + vehicles[idx].kind, 1.8);
        if (vehicles[idx].isPolice) addWanted(Math.max(2, player.wanted + 1));
      }
    }
  }

  // Combine keyboard + native virtual analog stick
  let ax: number = (input.right ? 1 : 0) - (input.left ? 1 : 0);
  let ay: number = (input.down ? 1 : 0) - (input.up ? 1 : 0);
  if (Math.hypot(input.stickX, input.stickY) > 0.08) {
    ax = input.stickX;
    ay = input.stickY;
  }

  const inCar: boolean = player.carIndex >= 0;
  let speedMph: number = 0;

  if (inCar) {
    const car = vehicles[player.carIndex];
    const boosting: boolean = input.sprint && player.nitro > 4;
    if (boosting) player.nitro = Math.max(0, player.nitro - 28 * dt);
    else player.nitro = Math.min(100, player.nitro + 8 * dt);

    // Intuitive driving: keyboard uses W/S throttle + A/D steer; analog stick steers toward vector smoothly
    let throttle: number = (input.up ? 1 : 0) - (input.down ? 1 : 0);
    let steer: number = (input.right ? 1 : 0) - (input.left ? 1 : 0);
    const stickMag: number = Math.hypot(input.stickX, input.stickY);
    if (stickMag > 0.12) {
      const targetAng: number = Math.atan2(input.stickY, input.stickX);
      let diff: number = targetAng - car.angle;
      while (diff > Math.PI) diff -= Math.PI * 2;
      while (diff < -Math.PI) diff += Math.PI * 2;
      steer = clamp(diff * 2.2, -1, 1);
      throttle = Math.abs(diff) > 2.25 ? -stickMag * 0.75 : stickMag;
    }

    const prevX: number = car.x;
    const prevY: number = car.y;
    stepVehicle(car, { throttle: throttle, steer: steer, handbrake: input.brake, boost: boosting }, dt);
    car.x = clamp(car.x, 30, city.width - 30);
    car.y = clamp(car.y, 30, city.height - 30);

    // Building collisions via spatial grid
    const nearBuildings = city.grid.queryCircle(car.x, car.y, car.r + 16);
    for (let i = 0; i < nearBuildings.length; i++) {
      const impact: number = resolveCircleRect(car, nearBuildings[i], 0.28);
      if (impact > 110) {
        playSfx(audio, 'crash');
        triggerShake(shake, clamp(impact / 28, 3, 14));
        emitBurst(particles, car.x, car.y, 8, { color: '#FACC15', minSpeed: 40, maxSpeed: 160, life: 0.35, r: 2.6 });
        car.hp = Math.max(15, car.hp - impact * 0.04);
      }
    }

    // Tire skid marks & drift smoke
    if (car.drifting || boosting) {
      if (skids.length >= MAX_SKIDS) skids.shift();
      skids.push({ x1: prevX, y1: prevY, x2: car.x, y2: car.y, alpha: 0.42 });
      emitBurst(particles, car.x - Math.cos(car.angle) * 20, car.y - Math.sin(car.angle) * 20, 1, {
        color: boosting ? '#38BDF8' : 'rgba(203,213,225,0.65)',
        minSpeed: 10, maxSpeed: 38, life: 0.32, r: boosting ? 4 : 3.2
      });
    }

    player.x = car.x;
    player.y = car.y;
    player.angle = car.angle;
    speedMph = Math.round(car.speed * 0.24);
    setEngineRpm(audio, car.speed / 440 + (boosting ? 0.35 : 0), true);
  } else {
    setEngineRpm(audio, 0, false);
    const sprinting: boolean = input.sprint && player.nitro > 2;
    const moveSpd: number = sprinting ? 205 : 132;
    const mag: number = Math.hypot(ax, ay);
    if (mag > 0.05) {
      const nx: number = ax / Math.max(1, mag);
      const ny: number = ay / Math.max(1, mag);
      player.vx = nx * moveSpd;
      player.vy = ny * moveSpd;
      player.angle = Math.atan2(ny, nx);
      if (sprinting) player.nitro = Math.max(0, player.nitro - 18 * dt);
    } else {
      player.vx = 0; player.vy = 0;
    }
    if (!sprinting) player.nitro = Math.min(100, player.nitro + 14 * dt);
    player.x = clamp(player.x + player.vx * dt, 22, city.width - 22);
    player.y = clamp(player.y + player.vy * dt, 22, city.height - 22);
    const nearB = city.grid.queryCircle(player.x, player.y, player.r + 10);
    for (let i = 0; i < nearB.length; i++) resolveCircleRect(player, nearB[i], 0);
  }

  // Update AI traffic & police
  for (let i = 0; i < vehicles.length; i++) {
    const v = vehicles[i];
    if (i === player.carIndex) continue;
    const isChasing: boolean = !!v.isPolice && player.wanted > 0;
    if (isChasing || v.aiTargetX !== undefined) {
      stepAiVehicle(v, city, player.x, player.y, isChasing, dt);
    } else {
      v.vx *= Math.exp(-3 * dt);
      v.vy *= Math.exp(-3 * dt);
      v.x += v.vx * dt;
      v.y += v.vy * dt;
    }

    // Vehicle-to-vehicle bump with player car
    if (inCar) {
      const pCar = vehicles[player.carIndex];
      const dx: number = pCar.x - v.x;
      const dy: number = pCar.y - v.y;
      const dist: number = Math.hypot(dx, dy);
      const minD: number = pCar.r + v.r;
      if (dist > 0.1 && dist < minD) {
        const nx: number = dx / dist;
        const ny: number = dy / dist;
        const push: number = (minD - dist) * 0.55;
        pCar.x += nx * push; pCar.y += ny * push;
        v.x -= nx * push; v.y -= ny * push;
        const rel: number = Math.hypot(pCar.vx - v.vx, pCar.vy - v.vy);
        pCar.vx += nx * 70; pCar.vy += ny * 70;
        v.vx -= nx * 110; v.vy -= ny * 110;
        if (rel > 125) {
          playSfx(audio, 'crash');
          triggerShake(shake, 7);
          emitBurst(particles, (pCar.x + v.x) * 0.5, (pCar.y + v.y) * 0.5, 10, { color: '#FB923C', minSpeed: 40, maxSpeed: 180, life: 0.35, r: 3 });
          if (v.isPolice) addWanted(Math.min(5, player.wanted + 1));
          else if (rel > 230) addWanted(Math.max(1, player.wanted));
        }
      }
    }
  }

  // Pedestrians
  for (let i = 0; i < peds.length; i++) {
    const p = peds[i];
    if (!p.alive) continue;
    const dp: number = Math.hypot(p.x - player.x, p.y - player.y);
    if (inCar && dp < 24 && vehicles[player.carIndex].speed > 130) {
      p.panicTimer = 3.5;
      p.angle = Math.atan2(p.y - player.y, p.x - player.x);
      addWanted(Math.max(1, player.wanted));
      player.cash += 25;
      emitBurst(particles, p.x, p.y, 6, { color: '#34D399', minSpeed: 30, maxSpeed: 90, life: 0.4, r: 2.5 });
      playSfx(audio, 'cash');
    }
    const spd: number = p.panicTimer > 0 ? 115 : 32;
    if (p.panicTimer > 0) p.panicTimer -= dt;
    p.x = clamp(p.x + Math.cos(p.angle) * spd * dt, 24, city.width - 24);
    p.y = clamp(p.y + Math.sin(p.angle) * spd * dt, 24, city.height - 24);
    if (Math.random() < 0.01) p.angle += (Math.random() - 0.5) * 1.4;
    const nb = city.grid.queryCircle(p.x, p.y, 12);
    for (let k = 0; k < nb.length; k++) {
      if (resolveCircleRect(p, nb[k], 0.2) > 0) p.angle += Math.PI * 0.6;
    }
  }

  // Pickups
  for (let i = 0; i < pickups.length; i++) {
    const it = pickups[i];
    if (!it.alive) {
      it.respawn -= dt;
      if (it.respawn <= 0) it.alive = true;
      continue;
    }
    if (Math.hypot(it.x - player.x, it.y - player.y) < 30) {
      it.alive = false;
      it.respawn = 20;
      if (it.kind === 'cash') { player.cash += 150; notify('+$150 Stash Collected', 1.6); playSfx(audio, 'cash'); }
      else if (it.kind === 'nitro') { player.nitro = 100; notify('Nitro Refilled!', 1.6); playSfx(audio, 'pickup'); }
      else { player.hp = 100; if (inCar) vehicles[player.carIndex].hp = 100; notify('Full Repair & Health', 1.6); playSfx(audio, 'pickup'); }
      emitBurst(particles, it.x, it.y, 10, { color: '#38BDF8', minSpeed: 30, maxSpeed: 110, life: 0.4, r: 3 });
      persistProgress();
    }
  }

  // Wanted decay & police siren sound
  if (player.wanted > 0) {
    player.wantedCooldown -= dt;
    sirenTimer -= dt;
    if (sirenTimer <= 0) { sirenTimer = 0.65; playSfx(audio, 'siren'); }
    if (player.wantedCooldown <= 0) {
      player.wanted--;
      player.wantedCooldown = 12;
      if (player.wanted === 0) notify('Wanted level cleared', 2.0);
    }
  }

  // Active mission loop
  mission.timer -= dt;
  const missionDist: number = Math.hypot(mission.x - player.x, mission.y - player.y);
  if (missionDist < 54) {
    player.cash += mission.reward;
    player.missionsDone++;
    player.nitro = Math.min(100, player.nitro + 40);
    playSfx(audio, 'mission');
    emitBurst(particles, mission.x, mission.y, 20, { color: '#FACC15', minSpeed: 50, maxSpeed: 180, life: 0.55, r: 3.5 });
    notify('MISSION PASSED +$' + mission.reward, 2.8);
    mission = createNextMission(city, player.x, player.y, player.missionsDone);
    persistProgress();
  } else if (mission.timer <= 0) {
    notify('Contract expired · New target set', 2.2);
    mission = createNextMission(city, player.x, player.y, player.missionsDone);
  }

  // Camera zoom pulls back smoothly at high driving speed
  const targetZoom: number = inCar ? clamp(0.94 - speedMph * 0.0022, 0.68, 0.94) : 1.05;
  cam.zoom = lerp(cam.zoom, targetZoom, dt * 3.5);
  const leadX: number = inCar ? vehicles[player.carIndex].vx * 0.22 : 0;
  const leadY: number = inCar ? vehicles[player.carIndex].vy * 0.22 : 0;
  cam.follow(player.x, player.y, dt, 6.5, leadX, leadY);
  shake.step(dt);
  stepParticles(particles, dt);

  // ---- RENDER ----
  ctx.fillStyle = '#0B0D12';
  ctx.fillRect(0, 0, w, h);

  cam.begin(ctx, w, h, shake.x, shake.y);
  drawCity25D(ctx, city, cam, w, h, elapsed);

  const viewPadX: number = (w * 0.62) / cam.zoom + 90;
  const viewPadY: number = (h * 0.62) / cam.zoom + 90;
  const minVX: number = cam.x - viewPadX;
  const maxVX: number = cam.x + viewPadX;
  const minVY: number = cam.y - viewPadY;
  const maxVY: number = cam.y + viewPadY;

  // Batched, frustum-culled skid marks (single stroke call)
  if (skids.length > 0) {
    ctx.lineWidth = 3.5;
    ctx.strokeStyle = 'rgba(15, 18, 25, 0.38)';
    ctx.beginPath();
    let anySkid: boolean = false;
    for (let i = 0; i < skids.length; i++) {
      const sk = skids[i];
      if ((sk.x1 < minVX && sk.x2 < minVX) || (sk.x1 > maxVX && sk.x2 > maxVX) ||
          (sk.y1 < minVY && sk.y2 < minVY) || (sk.y1 > maxVY && sk.y2 > maxVY)) continue;
      ctx.moveTo(sk.x1, sk.y1);
      ctx.lineTo(sk.x2, sk.y2);
      anySkid = true;
    }
    if (anySkid) ctx.stroke();
  }

  // Mission pulsing beacon (culled when offscreen)
  if (mission.x >= minVX && mission.x <= maxVX && mission.y >= minVY && mission.y <= maxVY) {
    const pulse: number = 32 + Math.sin(elapsed * 5.2) * 8;
    ctx.strokeStyle = '#FACC15';
    ctx.lineWidth = 3;
    ctx.beginPath(); ctx.arc(mission.x, mission.y, pulse, 0, Math.PI * 2); ctx.stroke();
    ctx.fillStyle = 'rgba(250, 204, 21, 0.18)';
    ctx.fill();
  }

  // Frustum-culled pickups
  for (let i = 0; i < pickups.length; i++) {
    const it = pickups[i];
    if (!it.alive) continue;
    if (it.x < minVX || it.x > maxVX || it.y < minVY || it.y > maxVY) continue;
    ctx.fillStyle = it.kind === 'cash' ? '#22C55E' : (it.kind === 'nitro' ? '#38BDF8' : '#F43F5E');
    ctx.beginPath(); ctx.arc(it.x, it.y, 9 + Math.sin(elapsed * 4 + i) * 1.5, 0, Math.PI * 2); ctx.fill();
  }

  // Frustum-culled pedestrians
  for (let i = 0; i < peds.length; i++) {
    const p = peds[i];
    if (p.x < minVX || p.x > maxVX || p.y < minVY || p.y > maxVY) continue;
    ctx.fillStyle = p.shirt;
    ctx.beginPath(); ctx.arc(p.x, p.y, 6, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = '#FDE68A';
    ctx.beginPath(); ctx.arc(p.x + Math.cos(p.angle) * 2, p.y + Math.sin(p.angle) * 2, 3.2, 0, Math.PI * 2); ctx.fill();
  }

  const isNight: boolean = timeOfDay < 6.5 || timeOfDay > 18.2;
  // Frustum-culled vehicles (extra margin for night headlight cones)
  const carMinX: number = minVX - 120;
  const carMaxX: number = maxVX + 120;
  const carMinY: number = minVY - 120;
  const carMaxY: number = maxVY + 120;
  for (let i = 0; i < vehicles.length; i++) {
    const v = vehicles[i];
    if (v.x < carMinX || v.x > carMaxX || v.y < carMinY || v.y > carMaxY) continue;
    drawVehicle(ctx, v, elapsed, isNight);
  }

  // Player on foot
  if (!inCar) {
    ctx.save();
    ctx.translate(player.x, player.y);
    ctx.rotate(player.angle);
    ctx.fillStyle = '#FFFFFF';
    ctx.beginPath(); ctx.arc(0, 0, 8.5, 0, Math.PI * 2); ctx.fill();
    ctx.fillStyle = '#2563EB';
    ctx.fillRect(-4, -6, 8, 12);
    ctx.fillStyle = '#FDE68A';
    ctx.beginPath(); ctx.arc(3, 0, 4.2, 0, Math.PI * 2); ctx.fill();
    ctx.restore();
  }

  // Particles
  drawParticles(ctx, particles);

  // 2.5D Extruded perspective roofs drawn above cars for authentic GTA depth
  drawCity25D.drawRoofs(ctx, city, cam, w, h);

  cam.end(ctx);

  // Day/night atmosphere tint
  drawDayNightOverlay(ctx, w, h, timeOfDay);

  // Minimap blips
  const blips = [
    { x: mission.x, y: mission.y, color: '#FACC15', r: 4, pinToEdge: true }
  ];
  for (let i = 0; i < vehicles.length; i++) {
    if (vehicles[i].isPolice) {
      blips.push({ x: vehicles[i].x, y: vehicles[i].y, color: '#EF4444', r: 3.2, pinToEdge: player.wanted > 0 });
    }
  }
  for (let i = 0; i < pickups.length; i++) {
    if (pickups[i].alive) {
      blips.push({ x: pickups[i].x, y: pickups[i].y, color: '#34D399', r: 2.2, pinToEdge: false });
    }
  }

  const hrs: number = Math.floor(timeOfDay);
  const mins: number = Math.floor((timeOfDay - hrs) * 60);
  const clockText: string = String(hrs).padStart(2, '0') + ':' + String(mins).padStart(2, '0');

  drawGrandMetroHud(ctx, {
    width: w,
    height: h,
    cash: player.cash,
    hp: player.hp,
    nitro: player.nitro,
    wanted: player.wanted,
    missionsDone: player.missionsDone,
    speedMph: speedMph,
    inCar: inCar,
    carName: inCar ? vehicles[player.carIndex].kind : '',
    carHp: inCar ? vehicles[player.carIndex].hp : 100,
    nearCarPrompt: !inCar && findNearestCar(62) >= 0,
    district: districtAt(player.x, player.y, city.width, city.height),
    clockText: clockText,
    missionTitle: mission.title,
    missionTimer: mission.timer,
    missionReward: mission.reward,
    missionDist: missionDist,
    missionAngle: Math.atan2(mission.y - player.y, mission.x - player.x),
    playerX: player.x,
    playerY: player.y,
    playerAngle: player.angle,
    showFullMap: showFullMap,
    toastText: toastText,
    muted: audio.muted,
    cityRects: cityRects,
    blips: blips,
    worldW: city.width,
    worldH: city.height
  });
});
    """.trimIndent()

    fun grandMetroFiles(): List<BundledFileSpec> = listOf(
        BundledFileSpec("src/config.ts", "typescript", GRAND_METRO_CONFIG_TS),
        BundledFileSpec("src/entities.ts", "typescript", GRAND_METRO_ENTITIES_TS),
        BundledFileSpec("src/hud.ts", "typescript", GRAND_METRO_HUD_TS),
        BundledFileSpec("src/main.ts", "typescript", GRAND_METRO_MAIN_TS)
    )

    fun buildGrandMetroProject(title: String = GRAND_METRO_TITLE): ArkProject {
        val result = ArkProjectBundler.bundleSpecs(
            specs = grandMetroFiles(),
            projectTitle = title,
            preferredEntryPath = "src/main.ts"
        )
        return result.project.copy(
            description = "2.5D Open-World Sandbox · Cars, Traffic AI, Police, Missions, Day/Night & SFX"
        )
    }
}
