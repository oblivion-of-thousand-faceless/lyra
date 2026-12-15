// One scene per skin, all built from the same three parts: a slow ground of colour that follows the
// clock, a little weather of the skin's own (stars, pollen, neon rain, paw prints), and the person's
// lights — one for every day in the last thirty they checked in or wrote.
import { seasonOf } from '../../lib/theme';
import { dayPhase, glowSprite, rng, toRgb, type Clear, type Scene, type SceneMaker } from './engine';

type Rgb = string;
type Phase = ReturnType<typeof dayPhase>;
/** Two colours per part of the day: what the ground glows with at dawn, by day, at dusk, at night. */
type Palette = { dawn: [Rgb, Rgb]; day: [Rgb, Rgb]; dusk: [Rgb, Rgb]; night: [Rgb, Rgb]; alpha: number };

function mix(p: Palette, ph: Phase, i: 0 | 1): Rgb {
  const parts: [number, Rgb][] = [[ph.dawn, p.dawn[i]], [ph.day, p.day[i]], [ph.dusk, p.dusk[i]], [ph.night, p.night[i]]];
  const out = [0, 0, 0];
  for (const [wt, rgb] of parts) rgb.split(',').forEach((v, k) => { out[k] += wt * +v; });
  return out.map((v) => Math.round(v)).join(',');
}

/**
 * The ground: a few very large, very soft blobs of colour drifting on periods that never line up.
 * Drawn into a canvas an eighth of the size and stretched — it is all low frequencies, so the stretch
 * is invisible and the fill cost drops by sixty-four.
 */
function ground(p: Palette) {
  const small = document.createElement('canvas');
  const sg = small.getContext('2d')!;
  let w = 0, h = 0, colours: [Rgb, Rgb] = ['0,0,0', '0,0,0'], stamp = -1;
  const blobs = [
    { x: 0.16, y: 0.06, r: 0.62, px: 71, py: 97, c: 0 }, { x: 0.92, y: 0.0, r: 0.55, px: 89, py: 61, c: 1 },
    { x: 0.72, y: 0.95, r: 0.6, px: 113, py: 79, c: 0 }, { x: 0.05, y: 0.8, r: 0.45, px: 67, py: 131, c: 1 },
  ] as const;
  return {
    resize(W: number, H: number) { w = W; h = H; small.width = Math.max(2, Math.round(W / 8)); small.height = Math.max(2, Math.round(H / 8)); },
    draw(g: CanvasRenderingContext2D, t: number) {
      const minute = Math.floor(Date.now() / 60000);
      if (minute !== stamp) { stamp = minute; const ph = dayPhase(); colours = [mix(p, ph, 0), mix(p, ph, 1)]; }
      const sw = small.width, sh = small.height;
      sg.clearRect(0, 0, sw, sh);
      for (const b of blobs) {
        const x = (b.x + 0.06 * Math.sin((t / b.px) * 6.283)) * sw, y = (b.y + 0.05 * Math.cos((t / b.py) * 6.283)) * sh;
        const r = b.r * Math.max(sw, sh);
        const grad = sg.createRadialGradient(x, y, 0, x, y, r);
        grad.addColorStop(0, `rgba(${colours[b.c]},${p.alpha})`);
        grad.addColorStop(1, `rgba(${colours[b.c]},0)`);
        sg.fillStyle = grad; sg.fillRect(0, 0, sw, sh);
      }
      g.imageSmoothingEnabled = true;
      g.drawImage(small, 0, 0, w, h);
    },
  };
}

type Light = { x: number; y: number; s: number; ph: number; pr: number; born: number; fx: number; fy: number };

/**
 * The person's own lights. Their places come from a seed that is theirs, so it is the same
 * constellation every visit — and the newest one arrives from wherever the good thing just happened.
 */
function lights(seed: number, count: number, sprite: HTMLCanvasElement, o: { additive: boolean; size: [number, number]; top: number; clear: () => Clear[] }) {
  let w = 0, h = 0, n = count, list: Light[] = [], origin: { x: number; y: number; at: number } | null = null, clock = 0;
  const sparks: { x: number; y: number; vx: number; vy: number; life: number }[] = [];
  const seat = (i: number): Light => {
    const r = rng(seed * 131 + i * 7919);
    // towards the top and the edges: that is where the ground shows between the cards
    const x = r(), y = o.top + Math.pow(r(), 1.5) * 0.72;
    return { x, y, s: o.size[0] + r() * (o.size[1] - o.size[0]), ph: r() * 6.283, pr: 3.2 + r() * 3.6, born: -10, fx: x, fy: y };
  };
  const fill = () => { list = Array.from({ length: n }, (_, i) => list[i] ?? seat(i)); };
  return {
    resize(W: number, H: number) { w = W; h = H; fill(); },
    set(next: number) {
      const before = n; n = Math.max(0, Math.min(30, next)); fill();
      // the one that was just earned flies in from where the tap was
      if (n > before && origin && clock - origin.at < 4) {
        const l = list[n - 1]; l.born = clock; l.fx = origin.x / (w || 1); l.fy = origin.y / (h || 1);
      }
    },
    burst(x: number, y: number) {
      origin = { x, y, at: clock };
      for (let i = 0; i < 14; i++) {
        const a = (i / 14) * 6.283 + Math.random() * 0.4, v = 26 + Math.random() * 46;
        sparks.push({ x, y, vx: Math.cos(a) * v, vy: Math.sin(a) * v - 14, life: 1 });
      }
    },
    draw(g: CanvasRenderingContext2D, t: number, dt: number, still: boolean) {
      clock = t;
      if (o.additive) g.globalCompositeOperation = 'lighter';
      // A light never burns behind a word. Measured, not guessed: the core of one under the greeting
      // took white-on-night from 15:1 to 1.4:1, on exactly the line a person reads first. It dims as
      // it nears the text and is gone under it, so it comes back as the page scrolls on.
      const zones = o.clear();
      const dim = (x: number, y: number, r: number) => {
        let k = 1;
        for (const z of zones) {
          const dx = Math.max(z.x - x, 0, x - (z.x + z.w)), dy = Math.max(z.y - y, 0, y - (z.y + z.h));
          k = Math.min(k, Math.max(0, (Math.hypot(dx, dy) - r) / 28));
        }
        return Math.min(1, k);
      };
      for (const l of list) {
        const age = t - l.born;
        const k = age < 1.6 ? 1 - Math.pow(1 - Math.max(0, age) / 1.6, 3) : 1;     // ease-out flight
        const x = (l.fx + (l.x - l.fx) * k) * w, y = (l.fy + (l.y - l.fy) * k) * h;
        const pulse = still ? 0.8 : 0.62 + 0.38 * Math.sin(l.ph + (t * 6.283) / l.pr);
        const s = l.s * (age < 1.6 ? 1 + (1 - k) * 1.4 : 1);
        g.globalAlpha = pulse * (age < 1.6 ? 0.5 + 0.5 * k : 1) * dim(x, y, s / 2);
        if (g.globalAlpha <= 0.01) continue;
        g.drawImage(sprite, x - s / 2, y - s / 2, s, s);
      }
      for (let i = sparks.length - 1; i >= 0; i--) {
        const p = sparks[i];
        p.x += p.vx * dt; p.y += p.vy * dt; p.vy += 24 * dt; p.life -= dt / 0.9;
        if (p.life <= 0) { sparks.splice(i, 1); continue; }
        g.globalAlpha = Math.sin(p.life * Math.PI) * 0.8;
        g.drawImage(sprite, p.x - 5, p.y - 5, 10, 10);
      }
      g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
    },
  };
}

function compose(parts: { ground: ReturnType<typeof ground>; scenery?: Scene; weather?: Scene; mine: ReturnType<typeof lights> }): Scene {
  return {
    resize(w, h) { parts.ground.resize(w, h); parts.scenery?.resize(w, h); parts.weather?.resize(w, h); parts.mine.resize(w, h); },
    draw(g, t, dt, still) {
      parts.ground.draw(g, t); parts.scenery?.draw(g, t, dt, still);
      parts.weather?.draw(g, t, dt, still); parts.mine.draw(g, t, dt, still);
    },
    burst(x, y) { parts.mine.burst(x, y); },
    setLights(n) { parts.mine.set(n); },
    play() { parts.weather?.play?.(); parts.scenery?.play?.(); },
  };
}

/**
 * What the skin is *of*. A skin called «ліс» that was a green gradient with dust in it was a colour
 * with a name (Taras, 2026-09-22: a forest needs trees). The scenery is drawn once, when the window
 * changes size, into a canvas of its own, and then costs one `drawImage` a frame. It keeps to the
 * foot and the far corners of the window — the words stand at the top, the panels over the middle.
 */
function scenery(paint: (x: CanvasRenderingContext2D, w: number, h: number) => void, o?: { sways?: boolean }): Scene {
  const layer = document.createElement('canvas');
  let w = 0, h = 0, gust = 0, front = 0;
  return {
    resize(W, H) {
      w = W; h = H; layer.width = Math.max(2, W); layer.height = Math.max(2, H);
      const x = layer.getContext('2d')!; x.clearRect(0, 0, W, H); paint(x, W, H);
    },
    draw(g, t, dt, still) {
      if (!o?.sways || gust <= 0.01 || still) { g.drawImage(layer, 0, 0, w, h); return; }
      // The gust as a wave through the wood: the crowns lean as the front passes, then settle.
      gust *= Math.exp(-dt * 0.45); front += dt * (w * 0.55);
      // Drawn in horizontal bands: the top of the wood moves most and the foot not at all, and
      // a band is shifted sideways by a smooth function of its height and place — so there is no seam
      // between neighbours, only a lean that grows towards the crowns.
      const band = 6, base = h * 0.62;                       // above `base` nothing sways: that is sky
      g.drawImage(layer, 0, 0, w, base, 0, 0, w, base);
      for (let sy = base; sy < h; sy += band) {
        const lift = 1 - (sy - base) / (h - base);           // 1 at the treetops, 0 at the ground
        const d = (w * 0.5 - front) / (w * 0.35);
        const shift = Math.exp(-d * d) * Math.sin(d * 3 + t * 6) * gust * 18 * lift * lift;
        g.drawImage(layer, 0, sy, w, band, shift, sy, w, band);
      }
    },
    play() { gust = 1; front = -w * 0.3; },
  };
}

/**
 * A wood, in rows. Each row is drawn opaque into a canvas of its own and laid down with one alpha:
 * drawn straight onto the scene, every place two half-transparent trees crossed came out darker, and a
 * forest looked like a pile of overlapping triangles — which is also what it was made of (Taras,
 * 2026-09-22). A fir here is a trunk and tiers of boughs that curve out and hang, scalloped along the
 * bottom edge; a broadleaf is a trunk, two limbs and a crown of overlapping rounds. `far` rows are
 * smaller, paler and stand higher up, and a band of mist lies between one row and the next.
 */
type Row = { base: number; size: [number, number]; step: number; alpha: number; fir: string; crowns: string[]; trunk: string; broad: number };
function woodland(x: CanvasRenderingContext2D, w: number, h: number, r: () => number, rows: Row[], o: { snow?: boolean; bare?: boolean; mist: string }) {
  for (const row of rows) {
    const layer = document.createElement('canvas'); layer.width = w; layer.height = h;
    const c = layer.getContext('2d')!;
    // the ground this row stands on: a long, low swell rather than a ruler line
    const a = r() * 6, b = r() * 6;
    const floor = (px: number) => h * row.base - Math.sin(px / 260 + a) * 10 - Math.sin(px / 97 + b) * 5;
    c.fillStyle = row.fir; c.beginPath(); c.moveTo(0, h);
    for (let px = 0; px <= w; px += 16) c.lineTo(px, floor(px));
    c.lineTo(w, h); c.closePath(); c.fill();
    for (let px = -30; px < w + 30; px += row.step * (0.6 + r() * 0.8)) {
      const th = row.size[0] + r() * (row.size[1] - row.size[0]), by = floor(px) + 4;
      if (r() < row.broad) broadleaf(c, px, by, th * 0.82, r, row, o);
      else fir(c, px, by, th, r, row, o);
    }
    x.globalAlpha = row.alpha; x.drawImage(layer, 0, 0); x.globalAlpha = 1;
    const mist = x.createLinearGradient(0, h * row.base - row.size[1] * 0.5, 0, h * row.base + 10);
    mist.addColorStop(0, `rgba(${o.mist},0)`); mist.addColorStop(1, `rgba(${o.mist},.30)`);
    x.fillStyle = mist; x.fillRect(0, h * row.base - row.size[1] * 0.5, w, row.size[1] * 0.5 + 10);
  }
}

function fir(c: CanvasRenderingContext2D, px: number, by: number, th: number, r: () => number, row: Row, o: { snow?: boolean }) {
  c.fillStyle = row.trunk; c.fillRect(px - th * 0.02, by - th * 0.16, th * 0.04, th * 0.18);
  const tiers = 6 + ((r() * 3) | 0), lean = (r() - 0.5) * th * 0.03;
  const bough = (top: number, bottom: number, half: number, cx: number) => {
    c.beginPath(); c.moveTo(cx, top);
    c.quadraticCurveTo(cx + half * 0.3, top + (bottom - top) * 0.62, cx + half, bottom);              // out and down: a bough hangs
    const n = 5;
    for (let j = 1; j <= n; j++) {                                                                   // the scalloped edge
      const x0 = cx + half - ((j - 0.5) / n) * half * 2, x1 = cx + half - (j / n) * half * 2;
      c.quadraticCurveTo(x0, bottom - (bottom - top) * 0.2, x1, bottom - (j === n ? 0 : (r() * 0.06) * (bottom - top)));
    }
    c.quadraticCurveTo(cx - half * 0.3, top + (bottom - top) * 0.62, cx, top);
    c.closePath(); c.fill();
  };
  for (let k = 0; k < tiers; k++) {
    const span = (th * 0.84) / tiers, top = by - th + k * span, bottom = top + span * 1.7;
    const half = th * (0.035 + ((k + 1) / tiers) * 0.2), cx = px + lean * (1 - k / tiers);
    c.fillStyle = row.fir; bough(top, bottom, half, cx);
    if (o.snow) { c.fillStyle = 'rgb(246,250,255)'; bough(top, top + span * 0.75, half * 0.62, cx); }
  }
}

function broadleaf(c: CanvasRenderingContext2D, px: number, by: number, th: number, r: () => number, row: Row, o: { snow?: boolean; bare?: boolean }) {
  c.strokeStyle = row.trunk; c.lineCap = 'round';
  const limb = (x0: number, y0: number, x1: number, y1: number, wd: number) => { c.lineWidth = wd; c.beginPath(); c.moveTo(x0, y0); c.quadraticCurveTo((x0 + x1) / 2, y0 - (y0 - y1) * 0.35, x1, y1); c.stroke(); };
  limb(px, by, px, by - th * 0.5, th * 0.05);
  limb(px, by - th * 0.36, px - th * 0.17, by - th * 0.62, th * 0.028);
  limb(px, by - th * 0.42, px + th * 0.19, by - th * 0.68, th * 0.028);
  if (o.bare) {                                                                                       // winter: the limbs, and twigs off them
    for (const d of [-1, 1]) for (let k = 0; k < 3; k++) limb(px + d * th * (0.06 + k * 0.05), by - th * (0.5 + k * 0.07), px + d * th * (0.16 + k * 0.06), by - th * (0.72 + k * 0.08), th * 0.014);
    return;
  }
  const crown = row.crowns[(r() * row.crowns.length) | 0];
  c.fillStyle = crown;
  for (let k = 0; k < 7; k++) {
    const ang = (k / 7) * 6.283 + r(), rad = th * (0.13 + r() * 0.07);
    c.beginPath(); c.arc(px + Math.cos(ang) * th * 0.15, by - th * 0.68 + Math.sin(ang) * th * 0.12, rad, 0, 6.283); c.fill();
  }
  c.beginPath(); c.arc(px, by - th * 0.7, th * 0.2, 0, 6.283); c.fill();
}

function leafSprite(rgb: string, vein: string): HTMLCanvasElement {
  const s = document.createElement('canvas'); s.width = s.height = 64;
  const x = s.getContext('2d')!;
  x.fillStyle = `rgb(${rgb})`;
  x.beginPath(); x.moveTo(32, 4); x.quadraticCurveTo(58, 22, 32, 60); x.quadraticCurveTo(6, 22, 32, 4); x.fill();
  x.strokeStyle = `rgba(${vein},.55)`; x.lineWidth = 2; x.beginPath(); x.moveTo(32, 8); x.lineTo(32, 58); x.stroke();
  return s;
}

// ---------------------------------------------------------------- light and dark: the aurora

const SOFT: Palette = {
  dawn: ['255,186,150', '150,214,228'], day: ['110,220,210', '140,184,255'],
  dusk: ['255,150,168', '168,148,240'], night: ['150,160,255', '255,186,214'], alpha: 0.2,
};

/** The same sky after dark: deeper and more saturated, because a pastel laid over near-black turns to mud. */
const DEEP: Palette = {
  dawn: ['214,110,120', '70,140,200'], day: ['30,168,170', '72,108,224'],
  dusk: ['176,72,150', '92,84,214'], night: ['64,84,206', '26,138,160'], alpha: 0.34,
};

/**
 * Curtains of light, for the dark room: vertical folds that drift and breathe, drawn additively over
 * the ground. The dark skin had the same blobs as the light one and the same dots as the night: the
 * lights are the person's own and stay, but the sky behind them is its own thing now.
 */
function curtains(seed: number, tones: string[]): Scene {
  let w = 0, h = 0;
  const r = rng(seed + 29);
  const folds = Array.from({ length: 5 }, (_, i) => ({ x: 0.1 + (i / 4) * 0.8 + (r() - 0.5) * 0.1, wid: 0.1 + r() * 0.14, top: 0.02 + r() * 0.1, len: 0.32 + r() * 0.28, ph: r() * 6.283, sp: 0.05 + r() * 0.06, k: i % tones.length }));
  const small = document.createElement('canvas'); const sg = small.getContext('2d')!;
  return {
    resize(W, H) { w = W; h = H; small.width = Math.max(2, W >> 2); small.height = Math.max(2, H >> 2); },
    draw(g, t) {
      const sw = small.width, sh = small.height;
      sg.clearRect(0, 0, sw, sh);
      sg.globalCompositeOperation = 'lighter';
      for (const f of folds) {
        const cx = (f.x + 0.06 * Math.sin(f.ph + t * f.sp * 6.283)) * sw, wid = f.wid * sw * (0.8 + 0.2 * Math.sin(f.ph * 2 + t * f.sp * 4));
        const top = f.top * sh, bottom = (f.top + f.len) * sh;
        // a fold is brightest along one edge and fades across: three narrow bands inside each
        for (let b = 0; b < 3; b++) {
          const bx = cx + (b - 1) * wid * 0.35 + Math.sin(f.ph + b + t * 0.09) * wid * 0.12;
          const gr = sg.createLinearGradient(0, top, 0, bottom);
          const a = 0.18 - b * 0.04;
          gr.addColorStop(0, `rgba(${tones[f.k]},0)`); gr.addColorStop(0.25, `rgba(${tones[f.k]},${a})`); gr.addColorStop(1, `rgba(${tones[(f.k + 1) % tones.length]},0)`);
          const gx = sg.createLinearGradient(bx - wid * 0.4, 0, bx + wid * 0.4, 0);
          gx.addColorStop(0, 'rgba(0,0,0,0)'); gx.addColorStop(0.5, 'rgba(255,255,255,1)'); gx.addColorStop(1, 'rgba(0,0,0,0)');
          sg.fillStyle = gr; sg.fillRect(bx - wid * 0.4, top, wid * 0.8, bottom - top);
          sg.globalCompositeOperation = 'destination-in'; sg.fillStyle = gx; sg.fillRect(bx - wid * 0.4, top, wid * 0.8, bottom - top);
          sg.globalCompositeOperation = 'lighter';
        }
      }
      g.globalCompositeOperation = 'lighter';
      g.imageSmoothingEnabled = true; g.drawImage(small, 0, 0, w, h);
      g.globalCompositeOperation = 'source-over';
    },
  };
}

export const aurora: SceneMaker = ({ lights: n, seed, css, clear }) => {
  const dark = css('color-scheme').includes('dark') || css('--bg').startsWith('#0') || css('--bg').startsWith('#1');
  const tone = toRgb(css('--primary'), '30,200,190');
  return compose({
    ground: ground(dark ? DEEP : { ...SOFT, alpha: 0.5 }),
    weather: dark ? curtains(seed, ['46,230,214', '90,150,255', '150,110,240']) : undefined,
    mine: lights(seed, n, dark ? starSprite(tone, 96, true) : glowSprite('255,255,255', 64, '255,255,255'), { additive: dark, size: dark ? [30, 60] : [26, 52], top: 0.03, clear }),
  });
};

// ---------------------------------------------------------------- starry night

/**
 * A star, as one is seen: a soft core with a halo, and — for the bright ones — four faint spikes
 * of diffraction. Three temperatures, because a sky of identical white points is a starfield in a
 * game, not a night (Taras, 2026-09-22: «якщо зоряне небо, то гарні зорі»).
 */
function starSprite(rgb: string, size: number, spikes: boolean): HTMLCanvasElement {
  const s = document.createElement('canvas'); s.width = s.height = size;
  const x = s.getContext('2d')!, c = size / 2;
  const halo = x.createRadialGradient(c, c, 0, c, c, c);
  halo.addColorStop(0, `rgba(${rgb},1)`); halo.addColorStop(0.18, `rgba(${rgb},.85)`);
  halo.addColorStop(0.42, `rgba(${rgb},.18)`); halo.addColorStop(1, `rgba(${rgb},0)`);
  x.fillStyle = halo; x.fillRect(0, 0, size, size);
  if (spikes) {
    for (const [dx, dy] of [[1, 0], [0, 1]] as const) {
      const g = x.createLinearGradient(c - dx * c, c - dy * c, c + dx * c, c + dy * c);
      g.addColorStop(0, `rgba(${rgb},0)`); g.addColorStop(0.5, `rgba(${rgb},.55)`); g.addColorStop(1, `rgba(${rgb},0)`);
      x.strokeStyle = g; x.lineWidth = Math.max(1, size / 40);
      x.beginPath(); x.moveTo(c - dx * c, c - dy * c); x.lineTo(c + dx * c, c + dy * c); x.stroke();
    }
  }
  return s;
}

export const night: SceneMaker = ({ lights: n, seed, clear }) => {
  type Star = { x: number; y: number; s: number; k: number; ph: number; sp: number; a: number };
  let w = 0, h = 0, stars: Star[] = [], wait = 25;
  let shot: { x: number; y: number; vx: number; vy: number; life: number } | null = null;
  // blue-white, white, warm — and the four bright kinds with spikes
  const tones = ['214,224,255', '255,255,255', '255,236,204'];
  const sprites = tones.map((c) => starSprite(c, 24, false)).concat(tones.map((c) => starSprite(c, 96, true)));
  let milky: HTMLCanvasElement | null = null;
  const weather: Scene = {
    resize(W, H) {
      w = W; h = H;
      const r = rng(seed + 17);
      stars = Array.from({ length: Math.min(420, Math.round((W * H) / 3600)) }, () => {
        const bright = r() < 0.06, z = r();
        return { x: r() * W, y: r() * H, s: bright ? 14 + r() * 22 : 2 + Math.pow(z, 2.2) * 6, k: (r() * 3 | 0) + (bright ? 3 : 0), ph: r() * 6.283, sp: 0.5 + r() * 1.4, a: bright ? 0.9 : 0.35 + z * 0.55 };
      });
      // the band of the Milky Way: a long soft diagonal of faint light, drawn once
      milky = document.createElement('canvas'); milky.width = W; milky.height = H;
      const m = milky.getContext('2d')!;
      m.save(); m.translate(W * 0.55, H * 0.4); m.rotate(-0.55);
      const band = m.createLinearGradient(0, -H * 0.36, 0, H * 0.36);
      band.addColorStop(0, 'rgba(200,214,255,0)'); band.addColorStop(0.35, 'rgba(200,214,255,.10)');
      band.addColorStop(0.5, 'rgba(226,232,255,.16)'); band.addColorStop(0.65, 'rgba(200,214,255,.10)'); band.addColorStop(1, 'rgba(200,214,255,0)');
      m.fillStyle = band; m.fillRect(-W * 1.5, -H * 0.36, W * 3, H * 0.72);
      m.restore();
      // and its dust: hundreds of the faintest points along the band
      const d = rng(seed + 19);
      m.fillStyle = 'rgba(230,236,255,.5)';
      for (let i = 0; i < W * H / 1400; i++) {
        const u = d() * 3 - 1.5, v = (d() + d() + d() - 1.5) * 0.24;   // gathered towards the middle of the band
        const px = W * 0.55 + (u * W) * Math.cos(-0.55) - (v * H) * Math.sin(-0.55), py = H * 0.4 + (u * W) * Math.sin(-0.55) + (v * H) * Math.cos(-0.55);
        m.globalAlpha = 0.25 + d() * 0.5; m.fillRect(px, py, 1, 1);
      }
    },
    draw(g, t, dt, still) {
      if (milky) g.drawImage(milky, 0, 0);
      // no star behind a word: a white pixel inside a white glyph is a hole in the letter
      const zones = clear();
      g.globalCompositeOperation = 'lighter';
      for (const s of stars) {
        // the whole sky turns, very slowly: a full width in about an hour
        const x = (s.x + t * 0.35) % w, y = s.y;
        if (zones.some((z) => x >= z.x - s.s && x <= z.x + z.w + s.s && y >= z.y - s.s && y <= z.y + z.h + s.s)) continue;
        // twinkle: the bright ones breathe slowly, the faint ones flicker a little
        const tw = still ? 0.85 : s.k >= 3 ? 0.8 + 0.2 * Math.sin(s.ph + t * s.sp * 0.6) : 0.55 + 0.45 * Math.sin(s.ph + t * s.sp * 1.8);
        g.globalAlpha = s.a * tw;
        const size = s.s * (s.k >= 3 ? 1 + 0.06 * Math.sin(s.ph * 2 + t * s.sp) : 1);
        g.drawImage(sprites[s.k], x - size / 2, y - size / 2, size, size);
      }
      g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
      if (still) return;
      // a shooting star: rare, dim, short, and only in the top third — never across what is being read
      if (!shot && (wait -= dt) <= 0) {
        wait = 45 + Math.random() * 50;
        shot = { x: Math.random() * w * 0.7, y: Math.random() * h * 0.28, vx: 250 + Math.random() * 120, vy: 80 + Math.random() * 60, life: 1 };
      }
      if (shot) {
        shot.x += shot.vx * dt; shot.y += shot.vy * dt; shot.life -= dt / 0.9;
        const a = Math.sin(Math.max(shot.life, 0) * Math.PI) * 0.65;
        const tx = shot.x - shot.vx * 0.2, ty = shot.y - shot.vy * 0.2;
        const grad = g.createLinearGradient(shot.x, shot.y, tx, ty);
        grad.addColorStop(0, `rgba(255,255,255,${a})`); grad.addColorStop(1, 'rgba(255,255,255,0)');
        g.strokeStyle = grad; g.lineWidth = 1.4; g.beginPath(); g.moveTo(shot.x, shot.y); g.lineTo(tx, ty); g.stroke();
        if (shot.life <= 0) shot = null;
      }
    },
  };
  const nebula: Palette = {
    dawn: ['150,130,255', '255,150,190'], day: ['120,150,255', '160,130,255'],
    dusk: ['190,120,255', '255,130,170'], night: ['110,130,255', '150,110,240'], alpha: 0.15,
  };
  const r = rng(seed + 43);
  const sky = scenery((x, w, h) => {
    // two ridges of hills at the foot of the sky
    for (const [base, amp, colour] of [[0.9, 0.05, 'rgba(38,48,110,.55)'], [0.96, 0.07, 'rgba(18,24,64,.8)']] as const) {
      const a = r() * 6, b = r() * 6;
      x.fillStyle = colour; x.beginPath(); x.moveTo(0, h);
      for (let px = 0; px <= w; px += 12) x.lineTo(px, h * base - Math.sin(px / 210 + a) * h * amp * 0.6 - Math.sin(px / 83 + b) * h * amp * 0.4);
      x.lineTo(w, h); x.closePath(); x.fill();
    }
  });
  // The moon is drawn every frame rather than into the scenery, because it has to give way: it hangs
  // in the open sky between the words and the day's tile, and fades out if a heading reaches it.
  const moon = document.createElement('canvas'); moon.width = moon.height = 320;
  {
    const x = moon.getContext('2d')!, c = 160, mr = 46;
    const halo = x.createRadialGradient(c, c, mr * 0.6, c, c, 158);
    halo.addColorStop(0, 'rgba(200,214,255,.26)'); halo.addColorStop(1, 'rgba(200,214,255,0)');
    x.fillStyle = halo; x.fillRect(0, 0, 320, 320);
    x.fillStyle = 'rgba(238,242,255,.95)'; x.beginPath(); x.arc(c, c, mr, 0, 6.283); x.fill();
    x.globalCompositeOperation = 'destination-out';
    x.beginPath(); x.arc(c + mr * 0.44, c - mr * 0.16, mr * 0.92, 0, 6.283); x.fill();
  }
  weather.play = () => { wait = 0; };
  const inner = weather.draw.bind(weather);
  let vw = 0, vh = 0;
  const innerResize = weather.resize.bind(weather);
  weather.resize = (W, H) => { vw = W; vh = H; innerResize(W, H); };
  weather.draw = (g, t, dt, still) => {
    inner(g, t, dt, still);
    const mx = vw * 0.6, my = Math.max(96, vh * 0.12);
    let k = 1;
    for (const z of clear()) {
      const dx = Math.max(z.x - mx, 0, mx - (z.x + z.w)), dy = Math.max(z.y - my, 0, my - (z.y + z.h));
      k = Math.min(k, Math.max(0, (Math.hypot(dx, dy) - 60) / 90));
    }
    if (k > 0.02) { g.globalAlpha = Math.min(1, k); g.drawImage(moon, mx - 160, my - 160); g.globalAlpha = 1; }
  };
  return compose({ ground: ground(nebula), scenery: sky, weather, mine: lights(seed, n, glowSprite('200,214,255'), { additive: true, size: [18, 34], top: 0.03, clear }) });
};

// ---------------------------------------------------------------- forest, paws, cyberpunk: drifting things

function drift(o: { count: (area: number) => number; sprite: (i: number) => HTMLCanvasElement; size: [number, number];
  vy: [number, number]; sway: number; alpha: number; additive?: boolean; spin?: boolean; seed: number;
  /** where words stand on the ground: nothing drifts across a letter */
  clear?: () => Clear[] }): Scene {
  type Mote = { x: number; y: number; s: number; vy: number; ph: number; k: number; rot: number };
  let h = 0, w = 0, wind = 0, gust = 0, motes: Mote[] = [];
  const sprites = [o.sprite(0), o.sprite(1), o.sprite(2)];
  return {
    resize(W, H) {
      h = H; w = W;
      const r = rng(o.seed + 5);
      motes = Array.from({ length: o.count(W * H) }, () => ({
        x: r() * W, y: r() * H, s: o.size[0] + r() * (o.size[1] - o.size[0]),
        vy: o.vy[0] + r() * (o.vy[1] - o.vy[0]), ph: r() * 6.283, k: (r() * 3) | 0, rot: (r() - 0.5) * 0.7,
      }));
    },
    draw(g, t, dt, still) {
      if (o.additive) g.globalCompositeOperation = 'lighter';
      const zones = o.clear?.() ?? [];
      // a gust rises over a second and dies away over several: it hit like a slap when it started at full
      if (gust > 0) { const take = Math.min(gust, 380 * dt); wind += take; gust -= take; }
      wind *= Math.exp(-dt * 0.55);
      for (const m of motes) {
        if (!still) { m.x += wind * (0.5 + m.s / o.size[1]) * dt; m.y += wind * 0.12 * Math.sin(m.ph) * dt; if (m.x > w + m.s) m.x = -m.s; m.y += m.vy * dt; if (m.y < -m.s) { m.y = h + m.s; } else if (m.y > h + m.s) { m.y = -m.s; } }
        const x = m.x + Math.sin(m.ph + t * 0.35) * o.sway;
        if (zones.some((z) => x > z.x - m.s && x < z.x + z.w + m.s && m.y > z.y - m.s && m.y < z.y + z.h + m.s)) continue;
        g.globalAlpha = o.alpha * (still ? 0.8 : 0.65 + 0.35 * Math.sin(m.ph * 2 + t * 0.6));
        if (o.spin) {
          g.save(); g.translate(x, m.y); g.rotate(m.rot + Math.sin(m.ph + t * 0.25) * 0.12);
          g.drawImage(sprites[m.k], -m.s / 2, -m.s / 2, m.s, m.s); g.restore();
        } else {
          g.drawImage(sprites[m.k], x - m.s / 2, m.y - m.s / 2, m.s, m.s);
        }
      }
      g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
    },
    play() { gust += 260; },
  };
}

function pawSprite(rgb: string): HTMLCanvasElement {
  const s = document.createElement('canvas'); s.width = s.height = 64;
  const x = s.getContext('2d')!; x.fillStyle = `rgb(${rgb})`;
  const dot = (cx: number, cy: number, rx: number, ry: number) => { x.beginPath(); x.ellipse(cx, cy, rx, ry, 0, 0, 6.283); x.fill(); };
  dot(32, 42, 14, 12); dot(14, 26, 6, 8); dot(26, 15, 6, 8); dot(39, 15, 6, 8); dot(51, 26, 6, 8);
  return s;
}

export const forest: SceneMaker = ({ lights: n, seed, clear }) => {
  const green: Palette = {
    dawn: ['255,214,150', '160,214,150'], day: ['150,214,150', '214,232,150'],
    dusk: ['255,186,130', '130,190,150'], night: ['120,206,160', '186,176,244'], alpha: 0.42,
  };
  const r = rng(seed + 41);
  const trees = scenery((x, w, h) => woodland(x, w, h, r, [
    { base: 0.87, size: [h * 0.12, h * 0.2], step: 58, alpha: 0.3, fir: 'rgb(120,166,134)', crowns: ['rgb(140,180,140)'], trunk: 'rgb(110,140,118)', broad: 0.12 },
    { base: 0.93, size: [h * 0.17, h * 0.27], step: 92, alpha: 0.5, fir: 'rgb(66,122,86)', crowns: ['rgb(96,150,96)', 'rgb(120,160,90)'], trunk: 'rgb(74,98,74)', broad: 0.18 },
    { base: 0.99, size: [h * 0.2, h * 0.34], step: 150, alpha: 0.78, fir: 'rgb(31,77,51)', crowns: ['rgb(52,110,64)', 'rgb(84,128,60)'], trunk: 'rgb(58,46,34)', broad: 0.22 },
  ], { mist: '238,243,238' }), { sways: true });
  // leaves, not dust: they turn as they come down, a few at a time
  const hues = ['198,138,52', '150,170,70', '206,104,58'];
  const leaves = drift({ seed, count: (a) => Math.min(16, Math.round(a / 90000)), sprite: (i) => leafSprite(hues[i % 3], '90,60,20'),
    size: [14, 24], vy: [9, 20], sway: 34, alpha: 0.7, spin: true, clear });
  return compose({ ground: ground(green), scenery: trees, weather: leaves, mine: lights(seed, n, glowSprite('255,244,200', 64, '255,255,255'), { additive: false, size: [26, 50], top: 0.03, clear }) });
};

export const paws: SceneMaker = ({ lights: n, seed, css, clear }) => {
  const warm: Palette = {
    dawn: ['255,196,140', '255,226,180'], day: ['255,206,150', '255,178,140'],
    dusk: ['255,160,130', '232,160,200'], night: ['255,176,160', '196,170,244'], alpha: 0.4,
  };
  const ink = toRgb(css('--primary'), '194,112,58');
  const prints = drift({ seed, count: (a) => Math.min(11, Math.round(a / 120000)), sprite: () => pawSprite(ink),
    size: [22, 40], vy: [-6, -3], sway: 10, alpha: 0.12, spin: true });
  const sill = scenery((x, w, h) => {
    // a cat sitting with its back to the room, at the foot of the far corner — and its tail over the edge
    const k = Math.min(1.25, Math.max(0.8, w / 1500)), cx = w - 150 * k, by = h;
    x.fillStyle = 'rgba(122,74,48,.34)';
    x.beginPath(); x.ellipse(cx, by - 62 * k, 58 * k, 78 * k, 0, 0, 6.283); x.fill();               // body
    x.beginPath(); x.arc(cx, by - 158 * k, 38 * k, 0, 6.283); x.fill();                               // head
    for (const d of [-1, 1]) {                                                                       // ears
      x.beginPath(); x.moveTo(cx + d * 34 * k, by - 176 * k); x.lineTo(cx + d * 26 * k, by - 222 * k); x.lineTo(cx + d * 6 * k, by - 190 * k); x.closePath(); x.fill();
    }
    x.strokeStyle = 'rgba(122,74,48,.34)'; x.lineWidth = 15 * k; x.lineCap = 'round';                   // tail
    x.beginPath(); x.moveTo(cx + 48 * k, by - 16 * k); x.bezierCurveTo(cx + 130 * k, by - 20 * k, cx + 120 * k, by - 96 * k, cx + 92 * k, by - 104 * k); x.stroke();
  });
  return compose({ ground: ground(warm), scenery: sill, weather: prints, mine: lights(seed, n, glowSprite('255,236,214', 64, '255,255,255'), { additive: false, size: [26, 50], top: 0.03, clear }) });
};

export const cyber: SceneMaker = ({ lights: n, seed, clear }) => {
  const neon: Palette = {
    dawn: ['255,47,176', '34,224,255'], day: ['34,224,255', '150,90,255'],
    dusk: ['255,47,176', '150,90,255'], night: ['255,47,176', '34,224,255'], alpha: 0.13,
  };
  // slow rain, not the Matrix: a few long streaks falling at walking pace
  type Drop = { x: number; y: number; v: number; len: number; c: string };
  let h = 0, surge = 0, drops: Drop[] = [], grid: HTMLCanvasElement | null = null;
  const weather: Scene = {
    resize(W, H) {
      h = H;
      const r = rng(seed + 9);
      drops = Array.from({ length: Math.min(26, Math.round(W / 60)) }, () => ({
        x: r() * W, y: r() * H, v: 26 + r() * 30, len: 40 + r() * 90, c: r() < 0.5 ? '255,47,176' : '34,224,255',
      }));
      // the horizon, drawn once: lines running to a vanishing point under the content
      grid = document.createElement('canvas'); grid.width = Math.max(2, W); grid.height = Math.max(2, Math.round(H * 0.3));
      const x = grid.getContext('2d')!; const gh = grid.height;
      x.strokeStyle = 'rgba(34,224,255,.16)'; x.lineWidth = 1;
      for (let i = -14; i <= 14; i++) { x.beginPath(); x.moveTo(W / 2 + i * 14, 0); x.lineTo(W / 2 + i * W * 0.16, gh); x.stroke(); }
      for (let j = 1; j <= 9; j++) { const y = gh * Math.pow(j / 9, 2.2); x.beginPath(); x.moveTo(0, y); x.lineTo(W, y); x.stroke(); }
      const fade = x.createLinearGradient(0, 0, 0, gh);
      fade.addColorStop(0, 'rgba(0,0,0,1)'); fade.addColorStop(0.5, 'rgba(0,0,0,.35)'); fade.addColorStop(1, 'rgba(0,0,0,0)');
      x.globalCompositeOperation = 'destination-out'; x.fillStyle = fade; x.fillRect(0, 0, W, gh);
    },
    play() { surge = 1; },
    draw(g, _t, dt, still) {
      surge *= Math.exp(-dt * 0.9);
      if (grid) g.drawImage(grid, 0, h - grid.height);
      for (const d of drops) {
        if (!still) { d.y += d.v * (1 + surge * 5) * dt; if (d.y - d.len > h) d.y = -10; }
        const grad = g.createLinearGradient(d.x, d.y - d.len, d.x, d.y);
        grad.addColorStop(0, `rgba(${d.c},0)`); grad.addColorStop(1, `rgba(${d.c},${0.34 + surge * 0.5})`);
        g.strokeStyle = grad; g.lineWidth = 1; g.beginPath(); g.moveTo(d.x, d.y - d.len); g.lineTo(d.x, d.y); g.stroke();
      }
    },
  };
  const r = rng(seed + 47);
  const city = scenery((x, w, h) => {
    for (const [base, top, colour, lit] of [[0.78, 0.2, 'rgba(60,24,110,.55)', 0], [0.86, 0.26, 'rgba(18,10,40,.92)', 1]] as const) {
      for (let px = -20; px < w + 20;) {
        const bw = 34 + r() * 74, bh = h * (0.06 + r() * top);
        x.fillStyle = colour; x.fillRect(px, h * base - bh + h * (1 - base), bw, bh + 4);
        if (lit) {                                                                                   // windows, a few of them lit
          for (let wy = h - bh + 10; wy < h - 8; wy += 13) for (let wx = px + 6; wx < px + bw - 8; wx += 11) {
            const on = r();
            if (on > 0.78) { x.fillStyle = on > 0.93 ? 'rgba(34,224,255,.75)' : 'rgba(255,47,176,.6)'; x.fillRect(wx, wy, 4, 6); }
          }
        }
        px += bw + 2 + r() * 8;
      }
    }
  });
  return compose({ ground: ground(neon), scenery: city, weather, mine: lights(seed, n, glowSprite('255,120,210'), { additive: true, size: [16, 28], top: 0.03, clear }) });
};

// ---------------------------------------------------------------- the seasons

/**
 * «Пори року»: the same wood, in whatever season it is where the person is. Blossom and drifting
 * petals; full leaf and the evening's fireflies; turning crowns and leaves coming down; snow on the
 * firs, bare limbs, and snow falling. The wood itself is one function — only what it wears changes.
 */
export const season: SceneMaker = ({ lights: n, seed, clear }) => {
  const now = seasonOf();
  const r = rng(seed + 53);
  const look = {
    spring: {
      sky: { dawn: ['255,200,214', '190,226,200'], day: ['190,232,196', '255,214,228'], dusk: ['255,182,204', '196,190,244'], night: ['170,214,190', '214,190,244'], alpha: 0.42 } as Palette,
      firs: ['rgb(150,190,160)', 'rgb(96,150,110)', 'rgb(52,104,72)'], trunk: 'rgb(96,78,62)', mist: '243,248,241', broad: 0.6,
      crowns: [['rgb(255,214,228)', 'rgb(214,236,206)'], ['rgb(255,183,207)', 'rgb(168,214,160)', 'rgb(255,236,242)'], ['rgb(246,160,190)', 'rgb(120,186,120)', 'rgb(255,224,234)']],
    },
    summer: {
      sky: { dawn: ['255,226,160', '190,226,170'], day: ['186,226,150', '255,236,160'], dusk: ['255,196,120', '170,206,150'], night: ['140,200,150', '200,200,120'], alpha: 0.42 } as Palette,
      firs: ['rgb(150,186,130)', 'rgb(92,146,84)', 'rgb(40,92,44)'], trunk: 'rgb(80,62,40)', mist: '246,247,236', broad: 0.5,
      crowns: [['rgb(170,204,140)'], ['rgb(112,168,92)', 'rgb(140,180,84)'], ['rgb(60,124,56)', 'rgb(88,140,52)']],
    },
    autumn: {
      sky: { dawn: ['255,204,150', '255,226,186'], day: ['255,210,150', '250,186,130'], dusk: ['255,160,110', '232,150,150'], night: ['236,170,120', '200,160,200'], alpha: 0.44 } as Palette,
      firs: ['rgb(176,170,130)', 'rgb(110,120,84)', 'rgb(58,76,48)'], trunk: 'rgb(74,48,28)', mist: '251,243,232', broad: 0.62,
      crowns: [['rgb(240,200,140)', 'rgb(226,170,120)'], ['rgb(232,150,64)', 'rgb(214,110,52)', 'rgb(240,190,80)'], ['rgb(196,84,32)', 'rgb(222,140,40)', 'rgb(160,52,36)']],
    },
    winter: {
      sky: { dawn: ['255,214,214', '200,226,250'], day: ['200,226,250', '226,236,250'], dusk: ['236,196,226', '170,196,240'], night: ['160,190,240', '200,190,240'], alpha: 0.44 } as Palette,
      firs: ['rgb(176,196,214)', 'rgb(110,140,168)', 'rgb(44,76,108)'], trunk: 'rgb(70,70,84)', mist: '238,243,248', broad: 0.3,
      crowns: [['rgb(200,214,228)'], ['rgb(150,170,190)'], ['rgb(90,110,134)']],
    },
  }[now];
  const wood = scenery((x, w, h) => woodland(x, w, h, r, [
    { base: 0.87, size: [h * 0.12, h * 0.2], step: 58, alpha: 0.34, fir: look.firs[0], crowns: look.crowns[0], trunk: look.firs[0], broad: look.broad * 0.6 },
    { base: 0.93, size: [h * 0.17, h * 0.27], step: 92, alpha: 0.56, fir: look.firs[1], crowns: look.crowns[1], trunk: look.trunk, broad: look.broad },
    { base: 0.99, size: [h * 0.2, h * 0.34], step: 150, alpha: 0.85, fir: look.firs[2], crowns: look.crowns[2], trunk: look.trunk, broad: look.broad },
  ], { mist: look.mist, snow: now === 'winter', bare: now === 'winter' }), { sways: true });
  const falling = {
    spring: () => drift({ seed, clear, count: (a) => Math.min(22, Math.round(a / 70000)), sprite: (i) => leafSprite(['255,183,207', '255,224,234', '246,160,190'][i % 3], '210,120,150'),
      size: [8, 14], vy: [8, 18], sway: 40, alpha: 0.8, spin: true }),
    summer: () => drift({ seed, clear, count: (a) => Math.min(24, Math.round(a / 60000)), sprite: () => glowSprite('255,226,120', 32),
      size: [5, 11], vy: [-8, -3], sway: 18, alpha: 0.6 }),
    autumn: () => drift({ seed, clear, count: (a) => Math.min(20, Math.round(a / 75000)), sprite: (i) => leafSprite(['222,140,40', '196,84,32', '240,190,80'][i % 3], '110,60,20'),
      size: [14, 26], vy: [10, 24], sway: 36, alpha: 0.8, spin: true }),
    winter: () => drift({ seed, clear, count: (a) => Math.min(70, Math.round(a / 22000)), sprite: () => glowSprite('255,255,255', 32, '255,255,255'),
      size: [4, 10], vy: [14, 34], sway: 22, alpha: 0.9 }),
  }[now]();
  return compose({ ground: ground(look.sky), scenery: wood, weather: falling,
    mine: lights(seed, n, glowSprite('255,244,214', 64, '255,255,255'), { additive: false, size: [26, 50], top: 0.03, clear }) });
};
