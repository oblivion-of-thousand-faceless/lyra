// Every skin has to be readable, not only pretty. The design system is the single source of colour,
// so the check reads it directly: if a token pair drops below the bar, this fails before anyone sees
// it on a screen. Ran locally first, on purpose — the palettes were fixed here before any CI knew.
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';

/** The forced-colors block hands every token over to the system, so it is not a palette of ours. */
function withoutForcedColors(css: string): string {
  const at = css.indexOf('@media (forced-colors: active)');
  if (at < 0) return css;
  let depth = 0;
  for (let i = css.indexOf('{', at); i < css.length; i += 1) {
    if (css[i] === '{') depth += 1;
    if (css[i] === '}') { depth -= 1; if (depth === 0) return css.slice(0, at) + css.slice(i + 1); }
  }
  return css.slice(0, at);
}

const CSS = withoutForcedColors(readFileSync(resolve(__dirname, 'index.css'), 'utf8'));

type Rgb = [number, number, number];

/**
 * Every set of tokens in the stylesheet, including the one nobody named.
 *
 * The default setting is "system", and a system-dark visitor is served by
 * `@media (prefers-color-scheme: dark) { :root:not([data-theme="light"]) }` — a block this parser
 * used to skip entirely, because it only looked for `:root[data-theme=…]`. So the palette most first
 * visitors actually saw was the one palette never audited, and it shipped a 1.44:1 action button
 * while this file was green. It is read as a skin of its own now.
 */
function blocks(): Record<string, Record<string, string>> {
  const out: Record<string, Record<string, string>> = {};
  const re = /:root(?:\[data-(?:theme|skin)="([a-z]+)"\])?(:not\(\[data-theme="light"\]\))?\s*\{([^}]*)\}/g;
  for (let m = re.exec(CSS); m; m = re.exec(CSS)) {
    const skin = m[2] ? 'system-dark' : (m[1] ?? 'light');
    out[skin] ??= {};
    for (const [, k, v] of m[3].matchAll(/--([a-z0-9-]+)\s*:\s*([^;]+);/g)) out[skin][k] = v.trim();
  }
  return out;
}

const ALL = blocks();
const base = ALL.light;

function value(token: string, skin: Record<string, string>): string | undefined {
  let v = skin[token] ?? base[token];
  for (let i = 0; v?.startsWith('var(') && i < 5; i += 1) {
    v = skin[v.slice(6, v.indexOf(')'))] ?? base[v.slice(6, v.indexOf(')'))];
  }
  return v;
}

function parse(v: string): { rgb: Rgb; a: number } | null {
  if (v.startsWith('#')) {
    const h = v.length === 4 ? [...v.slice(1)].map((c) => c + c).join('') : v.slice(1);
    return { rgb: [0, 2, 4].map((i) => parseInt(h.slice(i, i + 2), 16)) as Rgb, a: 1 };
  }
  const m = v.match(/rgba?\(([^)]+)\)/);
  if (!m) return null;
  const parts = m[1].split(',').map((x) => Number(x.trim()));
  return { rgb: parts.slice(0, 3) as Rgb, a: parts[3] ?? 1 };
}

const over = (fg: { rgb: Rgb; a: number }, bg: Rgb): Rgb =>
  fg.rgb.map((c, i) => c * fg.a + bg[i] * (1 - fg.a)) as Rgb;

function luminance([r, g, b]: Rgb): number {
  const f = (x: number) => (x / 255 <= 0.03928 ? x / 255 / 12.92 : (((x / 255) + 0.055) / 1.055) ** 2.4);
  return 0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(b);
}
const ratio = (a: Rgb, b: Rgb) => {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (hi + 0.05) / (lo + 0.05);
};

/**
 * text: 4.5 as WCAG asks for body copy; a hairline only has to be visible at all.
 *
 * Three additions after a review measured what was missing. `text-3` was licensed at 3:1 — the
 * allowance for *large* text — while every use of it in the portal is 10 to 13 pixels; it now has to
 * meet 4.5 on all three grounds it is actually drawn on. And two colours were only ever tested as
 * foregrounds, never as the ground they are used as: the main action button and every selected chip
 * write white on `--cta`, and a filled calendar day writes on `--primary`. On the dark skins those
 * were 1.15 and 2.09 — a dark rectangle on a dark card, which is what shipped.
 */
const PAIRS: [string, string, number][] = [
  ['text', 'bg', 4.5], ['text', 'panel', 4.5], ['text', 'panel-2', 4.5], ['text', 'panel-3', 4.5],
  ['text-2', 'panel', 4.5], ['text-2', 'bg', 4.5],
  ['text-3', 'panel', 4.5], ['text-3', 'bg', 4.5], ['text-3', 'panel-2', 4.5], ['text-3', 'panel-3', 4.5],
  ['primary', 'panel', 4.5], ['primary', 'bg', 4.5], ['primary', 'primary-soft', 4.5],
  ['success', 'panel', 4.5], ['success', 'success-soft', 4.5],
  ['warning', 'panel', 4.5], ['warning', 'warning-soft', 4.5],
  ['danger', 'panel', 4.5], ['danger', 'danger-soft', 4.5],
  ['violet', 'panel', 4.5], ['violet', 'violet-soft', 4.5],
  ['line-strong', 'panel', 1.4], ['line', 'panel', 1.2],
  // the action, and what is written on it
  ['cta', 'panel', 3], ['cta-ink', 'cta', 4.5],
  // and what is written on a filled primary surface
  ['on-primary', 'primary', 4.5],
  // a finished day, a done task and a kept habit are all a ✓ written on `--success`; white was
  // 1.46 on the cyberpunk green, so the mark a person is working towards was the one they could
  // not see. Every skin names the ink that survives on its own green.
  ['success-ink', 'success', 4.5],
  // the featured tile is a gradient, so its ink is checked on every stop of it — and so is the quieter
  // ink used for labels there, which is small text like any other
  ['feat-ink', 'feat-a', 4.5], ['feat-ink', 'feat-b', 4.5], ['feat-ink', 'feat-c', 4.5],
  ['feat-ink-2', 'feat-a', 4.5], ['feat-ink-2', 'feat-b', 4.5], ['feat-ink-2', 'feat-c', 4.5],
];

/** The angle on the colour wheel: two marks of the same hue read as the same thing, whatever they mean. */
function hue([r, g, b]: Rgb): number {
  const mx = Math.max(r, g, b), mn = Math.min(r, g, b), d = mx - mn;
  if (!d) return 0;
  const h = mx === r ? ((g - b) / d) % 6 : mx === g ? (b - r) / d + 2 : (r - g) / d + 4;
  return ((h * 60) + 360) % 360;
}
const hueGap = (a: Rgb, b: Rgb) => { const d = Math.abs(hue(a) - hue(b)); return Math.min(d, 360 - d); };

/**
 * Colour is also checked against what it sits *beside*, not only against its ground.
 *
 * On the paws skin «Ризик: високий» measured 1.00:1 against the ordinary tag «депресія» next to it,
 * sixteen degrees apart on the wheel — a high-risk flag and a word the therapist typed, the same
 * brown, separated by a small glyph. Every pair here passed the contrast check above, because that
 * one only ever compares a colour with the surface under it.
 *
 * A pair is distinct when it is far enough apart in hue, or different enough in lightness that hue
 * stops mattering.
 *
 * Two pairs are deliberately absent. Success against primary: on the forest skin both are green
 * because the brand is, and a ✓ that matches the brand is not a mark pretending to be something it is
 * not. Warning against primary: on a warm skin amber and brown are one family, and the palette cannot
 * pull them apart without giving up the skin — a warning and the brand both say "read this", while a
 * danger flag is the one mark that has to stand alone, so that is where the bar is.
 */
const DISTINCT: [string, string][] = [['danger', 'primary'], ['danger', 'text-2'], ['danger', 'warning']];

describe('a danger mark never reads as an ordinary one', () => {
  for (const name of ['light', 'dark', 'system-dark', 'night', 'cyber', 'forest', 'paws', 'spring', 'summer', 'autumn', 'winter']) {
    it(name, () => {
      const skin = ALL[name];
      const failures: string[] = [];
      for (const [a, b] of DISTINCT) {
        const x = parse(value(a, skin) ?? ''); const y = parse(value(b, skin) ?? '');
        if (!x || !y) continue;
        const gap = hueGap(x.rgb, y.rgb), lift = ratio(x.rgb, y.rgb);
        if (gap < 35 && lift < 2) failures.push(`${a} and ${b}: ${gap.toFixed(0)}° apart, ${lift.toFixed(2)}:1`);
      }
      expect(failures).toEqual([]);
    });
  }
});

describe('every skin stays readable', () => {
  for (const name of ['light', 'dark', 'system-dark', 'night', 'cyber', 'forest', 'paws', 'spring', 'summer', 'autumn', 'winter']) {
    it(name, () => {
      const skin = ALL[name];
      expect(skin, `the skin ${name} is missing from index.css`).toBeTruthy();
      const failures: string[] = [];
      // A soft tint is transparent, so what it ends up looking like depends on what is under it — and
      // these chips are drawn inside `panel-2` and `panel-3` at least as often as on `panel`. The test
      // composited them over `panel` only, which is the lightest of the three and the most forgiving:
      // «тривога 80/100» on its own tint measured 4.17 in the browser and 4.5 here.
      const grounds = ['panel', 'panel-2', 'panel-3']
        .map((k) => parse(value(k, skin) ?? '')).filter((x): x is { rgb: Rgb; a: number } => !!x)
        .map((x) => x.rgb);
      for (const [fg, bg, need] of PAIRS) {
        const f = parse(value(fg, skin) ?? ''); const b = parse(value(bg, skin) ?? '');
        if (!f || !b) continue;
        for (const under of b.a < 1 ? grounds : [grounds[0]]) {
          const ground = over(b, under);
          const got = ratio(over(f, ground), ground);
          if (got < need) failures.push(`${fg} on ${bg} over ${under.join()}: ${got.toFixed(2)} < ${need}`);
        }
      }
      expect(failures).toEqual([]);
    });
  }
});
