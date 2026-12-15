// The design system has to be enforced, not described.
//
// Every screen in the portal used to write its own radius, its own padding and its own shadow, while
// the skins declared tokens for all three — so "a skin changes the design" was true in the stylesheet
// and false on the screen: two skins rendered pixel-identical apart from hue.
//
// The first version of this guard was itself decorative. It watched `src/portal` alone, so the two
// places that actually broke the rules were both outside it; and it banned the exact spellings it had
// just fixed, so `rounded-2xl`, `rounded-l-[7px]` and `p-4` walked straight past. A check written to
// the width of the last example of a mistake is a check that will be green while the mistake ships.
//
// Two groups, with different reach:
//   * **Shape** — where the portal is drawn, including the shared primitives it draws with. A screen
//     says *what* a thing is (`surface`, `pad`, `pill`, `rounded-card`); the system decides how it
//     looks, and `Card`, `Button` and `Field` are the only files allowed to spell that out.
//   * **Legibility** — everywhere, cabinet included, because it is not a matter of taste: navy is
//     1.15:1 on a night panel and white on `--primary` is 2.09:1, so both were invisible wherever
//     they appeared.
import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';

/** Where the portal is drawn, plus the shared parts it renders. */
const SHAPE_DIRS = ['src/portal', 'src/components/icons'];
/**
 * The practice draws its own screens, and until now nothing watched them — so fifteen files wrote
 * `rounded-[20px] … shadow-card` by hand and two skins whose whole idea is "lines only" kept lifting
 * every card in the cabinet. Only the two rules that decide *whether a skin is a skin* apply here;
 * the cabinet keeps its own icon set and its own paddings for now.
 */
const CABINET = ['src/pages'];
const CABINET_SHAPE: Rule[] = [
  { pattern: /rounded-(?:[a-z]{1,2}-)?\[(?!var\()/, why: 'use rounded-card / rounded-inner / rounded-field / rounded-mark / pill' },
  { pattern: /\bshadow-(?:card|sm|md|xl|2xl)\b/, why: 'use the `surface` class, which reads --elev' },
];
/**
 * The shared files the portal actually renders. `src/components/domain` was outside every rule, and
 * the conversation lives there — so the one screen a client uses most drew identical 18-pixel bubbles
 * under every skin, with a library's send icon, while this file was green.
 */
const SHAPE_FILES = [
  'src/components/ui/Card.tsx', 'src/components/ui/Button.tsx', 'src/components/ui/Field.tsx',
  'src/components/ui/Dialog.tsx', 'src/components/ui/Sheet.tsx', 'src/components/ui/Misc.tsx',
  'src/components/ui/Charts.tsx', 'src/components/ui/Avatar.tsx', 'src/components/ui/DatePicker.tsx',
  'src/components/domain/Chat.tsx', 'src/components/domain/Journal.tsx', 'src/components/domain/Safety.tsx',
];
/** The three files that *are* the design system: they are where a shape is allowed to be written. */
const SYSTEM = ['src/components/ui/Card.tsx', 'src/components/ui/Button.tsx', 'src/components/ui/Field.tsx',
  // a face is round in every skin: this one is not a decision a palette gets to take
  'src/components/ui/Avatar.tsx'];

type Rule = { pattern: RegExp; why: string; except?: string[] };

const SHAPE: Rule[] = [
  {
    // a token in brackets is a token; a number in brackets is a decision taken at the wrong place
    pattern: /rounded-(?:[a-z]{1,2}-)?\[(?!var\()/,
    why: 'use rounded-card / rounded-inner / rounded-field / rounded-mark / pill',
  },
  {
    // `rounded-l-none` stays: joining two cells into one bar is a shape, not a radius
    pattern: /\brounded-(?:xl|2xl|3xl|lg|md|sm|none)\b/,
    why: 'use rounded-card / rounded-inner / rounded-field / rounded-mark / pill',
  },
  { pattern: /\brounded-full\b/, why: 'use `pill` — a skin decides whether its controls are round', except: SYSTEM },
  { pattern: /\bshadow-(?:card|sm|md|xl|2xl)\b/, why: 'use the `surface` class, which reads --elev' },
  { pattern: /(?<!--)\bshadow-lg\b(?!\))/, why: 'use [box-shadow:var(--shadow-lg)]' },
  // only a card's own air: `p-0`, `p-1`, `p-2` are spacing inside something, not the surface's padding
  { pattern: /\bp-[456]\b/, why: 'use the `pad` class, which reads --pad', except: SYSTEM },
  { pattern: /var\(--hero-grad\)/, why: 'the gradient hero is not part of the portal any more' },
  // the tell-tale of a row written by hand inside a card: a skin's air then stops at the card's edge
  { pattern: /\bsm:px-5\b/, why: 'use the `pad-row` class, which reads --pad', except: ['src/portal/PortalShell.tsx'] },
];

/** Only where the portal itself draws: the cabinet keeps its own icon set for now. */
const ICONS: Rule[] = [
  { pattern: /from 'lucide-react'/, why: 'the portal draws with its own icons' },
];
/** …which includes the shared components it renders — a dialog's close mark is on its screen too. */
const ICON_FILES = SHAPE_FILES;

/** Everywhere. A colour nobody can read is a bug, not a preference. */
const LEGIBILITY: Rule[] = [
  { pattern: /\bbg-navy\b/, why: 'use bg-cta — navy is 1.15:1 on the dark skins' },
  { pattern: /bg-primary[^"'`]*\btext-white\b/, why: 'use text-on-primary — white on primary is 2.09:1 on the dark skins' },
  // the same fault, twice more: every brand ground needs the ink its own skin names for it
  { pattern: /bg-cta\b[^"'`]*\btext-white\b/, why: 'use text-cta-ink — white on cta is 1.44:1 on the dark skins' },
  { pattern: /bg-success\b[^"'`]*\btext-white\b/, why: 'use text-success-ink — white on success is 1.46:1 on cyberpunk' },
  { pattern: /\btext-white\/\d/, why: 'a translucent white is the same colour with less of it — use the ground’s own ink' },
];

function files(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((e) => {
    const p = join(dir, e.name);
    if (e.isDirectory()) return files(p);
    return (e.name.endsWith('.tsx') || e.name.endsWith('.ts')) && !e.name.endsWith('.test.ts') ? [p] : [];
  });
}

function offendersIn(sources: string[], { pattern, except }: Rule): string[] {
  return sources
    .filter((f) => !(except ?? []).some((e) => f.endsWith(e)))
    .flatMap((f) => readFileSync(f, 'utf8').split('\n')
      .map((line, i) => ({ f, i: i + 1, line }))
      .filter(({ line }) => pattern.test(line)
        && !line.trimStart().startsWith('//') && !line.trimStart().startsWith('*'))
      .map(({ i, line }) => `${f}:${i}  ${line.trim().slice(0, 90)}`));
}

describe('the portal writes no shapes of its own', () => {
  const sources = [...SHAPE_DIRS.flatMap(files), ...SHAPE_FILES];
  const portalOnly = SHAPE_DIRS.flatMap(files);

  it('has screens to check', () => {
    expect(sources.length).toBeGreaterThan(15);
  });

  for (const rule of SHAPE) {
    it(`never writes ${rule.pattern.source}`, () => {
      expect(offendersIn(sources, rule), rule.why).toEqual([]);
    });
  }
  for (const rule of ICONS) {
    it(`never writes ${rule.pattern.source}`, () => {
      expect(offendersIn([...portalOnly, ...ICON_FILES], rule), rule.why).toEqual([]);
    });
  }
});

describe('the practice keeps the skin it was given', () => {
  const sources = CABINET.flatMap(files);
  for (const rule of CABINET_SHAPE) {
    it(`never writes ${rule.pattern.source}`, () => {
      expect(offendersIn(sources, rule), rule.why).toEqual([]);
    });
  }
});

describe('nothing anywhere is written in a colour nobody can read', () => {
  const everything = files('src');
  for (const rule of LEGIBILITY) {
    it(`never writes ${rule.pattern.source}`, () => {
      expect(offendersIn(everything, rule), rule.why).toEqual([]);
    });
  }
});
