// The living layer behind the portal.
//
// «Сьогодні надто суха, відлякує» — and it was: opaque cards on a flat ground, nothing on the screen
// that was not a control. The products people open every day are *places*: a lake that moves, a sky
// that follows the hour. One slow layer behind the content does that, and this is it.
//
// Two rules make it more than decoration.
//
//   * **It follows the person's own day.** The palette moves with the local clock, so 07:40 does not
//     look like 22:10 — which is the cheapest reason there is to look again tomorrow.
//   * **It accumulates.** Every day with a check-in or a journal entry in the last thirty adds one
//     light to the scene — a star, a firefly, a lantern. The sky fills in; nothing is ever taken away
//     inside the window, and there is no number anywhere. That is progress a gap cannot break: an empty
//     day is an empty place in the sky and nothing more, which is the opposite of a streak.
//
// And the rules that keep it from costing anybody anything: one canvas, 24 frames a second (slow
// motion looks identical at 24 and at 60), device pixel ratio capped, stopped while the tab is hidden,
// and under «тихо» or `prefers-reduced-motion` it is one composed still frame — never a blank ground,
// so the skin is as rich standing still as it is moving.

export interface Scene {
  resize(w: number, h: number): void;
  /** `still` — draw one composed frame and expect no more. */
  draw(g: CanvasRenderingContext2D, t: number, dt: number, still: boolean): void;
  /** Something good just happened at this point on the screen. */
  burst?(x: number, y: number): void;
  setLights?(n: number): void;
  /** The skin's own small event, asked for by hand: a gust through the leaves, a falling star, a surge of rain. */
  play?(): void;
}

/** Where words stand directly on the ground this frame, in viewport pixels. */
export type Clear = { x: number; y: number; w: number; h: number };
export type SceneMaker = (o: { lights: number; seed: number; css: (name: string) => string; clear: () => Clear[] }) => Scene;

type Handle = { burst(x: number, y: number): void; setLights(n: number): void; play(): void; destroy(): void };

const FPS = 24;
const MAX_DPR = 1.5;

export function runAmbient(host: HTMLElement, make: SceneMaker, o: { quiet: boolean; lights: number; seed: number }): Handle {
  // made here, not by React: a canvas is locked to its first context, and StrictMode runs an effect
  // twice on the same element — the second mount would inherit whatever the first teardown left
  const c = document.createElement('canvas');
  c.setAttribute('aria-hidden', 'true');
  c.style.cssText = 'position:absolute;inset:0;width:100%;height:100%;opacity:0;transition:opacity 1.4s ease';
  host.appendChild(c);
  const g = c.getContext('2d');
  if (!g) { c.remove(); return { burst() {}, setLights() {}, play() {}, destroy() {} }; }

  const styles = getComputedStyle(document.documentElement);
  // Text that stands on the ground with no panel under it marks itself `data-ambient-clear`. The
  // ground is fixed and the page scrolls, so where those words are is asked every frame — two or
  // three rectangles, twenty-four times a second.
  const clear = (): Clear[] => Array.from(document.querySelectorAll('[data-ambient-clear]'), (el) => {
    const r = el.getBoundingClientRect();
    return { x: r.left, y: r.top, w: r.width, h: r.height };
  });
  const scene = make({ lights: o.lights, seed: o.seed, css: (n) => styles.getPropertyValue(n).trim(), clear });
  const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
  const saver = (navigator as Navigator & { connection?: { saveData?: boolean } }).connection?.saveData === true;
  const still = () => o.quiet || mq.matches || saver;

  let raf = 0, last = 0, t = (Date.now() / 1000) % 3600, w = 0, h = 0, shown = false;

  const paint = (dt: number, frozen: boolean) => {
    g.clearRect(0, 0, w, h);
    scene.draw(g, t, dt, frozen);
    if (!shown) { shown = true; c.style.opacity = '1'; }
  };
  const fit = () => {
    const dpr = Math.min(window.devicePixelRatio || 1, MAX_DPR);
    w = host.clientWidth; h = host.clientHeight;
    c.width = Math.max(1, Math.round(w * dpr));
    c.height = Math.max(1, Math.round(h * dpr));
    g.setTransform(dpr, 0, 0, dpr, 0, 0);
    scene.resize(w, h);
    // always: setting `width` clears the canvas, and in motion the next frame may be 40 ms away — on a
    // phone the bar collapsing mid-scroll flashed the ground blank
    paint(0, still());
  };
  const frame = (now: number) => {
    raf = requestAnimationFrame(frame);
    if (now - last < 1000 / FPS - 1) return;
    // stepped by the clock, not by the frame: otherwise a 120 Hz screen runs the sky twice as fast
    const dt = Math.min((now - last) / 1000, 0.1);
    last = now; t += dt;
    paint(dt, false);
  };
  const sync = () => {
    cancelAnimationFrame(raf); raf = 0;
    if (still()) { paint(0, true); return; }
    // a tab opened in the background gets no animation frame until somebody looks at it, and the
    // ground must not be blank for whoever looks first — so a hidden page holds a composed frame
    if (document.hidden) { paint(0, true); return; }
    last = performance.now(); raf = requestAnimationFrame(frame);
  };

  // A still frame is composed around where the words are *now* — and then the page scrolls, or another
  // place is opened, and the words are somewhere else while the lights stay where they were dimmed.
  // Standing still is not the same as never being redrawn.
  let queued = 0;
  const again = () => {
    if (!still() || queued) return;
    queued = requestAnimationFrame(() => { queued = requestAnimationFrame(() => { queued = 0; paint(0, true); }); });
  };
  window.addEventListener('scroll', again, { passive: true, capture: true });
  window.addEventListener('hashchange', again);

  const ro = new ResizeObserver(fit);
  ro.observe(host);
  // and when the page changes height with no scroll at all — a list reloaded, a filter, a longer line
  const grown = new ResizeObserver(again);
  grown.observe(document.body);
  // the shell is at least a window tall, so on a short page the body never changes size while the
  // words inside it move: the content column is watched as well
  const column = document.getElementById('portal-main')?.firstElementChild;
  if (column) grown.observe(column);
  document.addEventListener('visibilitychange', sync);
  mq.addEventListener('change', sync);
  fit(); sync();

  return {
    burst(x, y) { if (!still()) scene.burst?.(x, y); },
    setLights(n) { scene.setLights?.(n); if (still()) paint(0, true); },
    play() { if (!still()) scene.play?.(); },
    destroy() {
      cancelAnimationFrame(raf); cancelAnimationFrame(queued); ro.disconnect(); grown.disconnect();
      window.removeEventListener('scroll', again, { capture: true });
      window.removeEventListener('hashchange', again);
      document.removeEventListener('visibilitychange', sync);
      mq.removeEventListener('change', sync);
      c.remove();
    },
  };
}

/** A small seeded generator: the same person's sky is the same sky every time they open it. */
export function rng(seed: number) {
  let s = seed | 0 || 1;
  return () => {
    s = Math.imul(s ^ (s >>> 15), 1 | s) + 0x6d2b79f5 | 0;
    let z = Math.imul(s ^ (s >>> 7), 61 | s) ^ s;
    z = (z ^ (z >>> 14)) >>> 0;
    return z / 4294967296;
  };
}

/** A soft round glow drawn once and stamped many times — `shadowBlur` per frame is what melts phones. */
/** `core` is the colour of the very centre: on a light ground a light is a white point in a tinted halo. */
export function glowSprite(rgb: string, size = 64, core = rgb): HTMLCanvasElement {
  const s = document.createElement('canvas');
  s.width = s.height = size;
  const x = s.getContext('2d')!;
  const r = size / 2;
  const grad = x.createRadialGradient(r, r, 0, r, r, r);
  grad.addColorStop(0, `rgba(${core},1)`);
  grad.addColorStop(0.12, `rgba(${core},.95)`);
  grad.addColorStop(0.3, `rgba(${rgb},.42)`);
  grad.addColorStop(1, `rgba(${rgb},0)`);
  x.fillStyle = grad;
  x.fillRect(0, 0, size, size);
  return s;
}

/** "#1ef3e4" / "rgb(30, 243, 228)" → "30,243,228". Canvas wants numbers; the skins speak CSS. */
export function toRgb(css: string, fallback = '255,255,255'): string {
  const v = css.trim();
  const hex = /^#([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(v);
  if (hex) {
    const x = hex[1].length === 3 ? hex[1].split('').map((ch) => ch + ch).join('') : hex[1];
    return `${parseInt(x.slice(0, 2), 16)},${parseInt(x.slice(2, 4), 16)},${parseInt(x.slice(4, 6), 16)}`;
  }
  const m = /rgba?\(\s*([\d.]+)[,\s]+([\d.]+)[,\s]+([\d.]+)/.exec(v);
  return m ? `${Math.round(+m[1])},${Math.round(+m[2])},${Math.round(+m[3])}` : fallback;
}

/**
 * Where in the day we are, as four weights that sum to one: dawn, day, dusk, night.
 * Interpolated, so the ground never jumps — and shifted a little by month, which is a whole sense of
 * season for the price of one line and no permission prompt.
 */
export function dayPhase(now = new Date()): { dawn: number; day: number; dusk: number; night: number } {
  const hour = now.getHours() + now.getMinutes() / 60;
  const summer = Math.cos(((now.getMonth() - 5.5) / 12) * 2 * Math.PI);        // +1 in June, −1 in December
  const rise = 6.5 - summer * 1.5, set = 19 + summer * 2;
  const bump = (at: number, width: number) => {
    let d = Math.abs(hour - at); d = Math.min(d, 24 - d);
    return Math.max(0, 1 - d / width);
  };
  const dawn = bump(rise, 2.2), dusk = bump(set, 2.4);
  const light = hour > rise && hour < set ? 1 : 0;
  const day = Math.max(0, light - dawn - dusk), night = Math.max(0, 1 - light - dawn - dusk);
  const sum = dawn + dusk + day + night || 1;
  return { dawn: dawn / sum, day: day / sum, dusk: dusk / sum, night: night / sum };
}
