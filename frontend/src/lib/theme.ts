import { useSyncExternalStore } from 'react';
import { roleKey } from './keys';
// Theme: the three modes plus the skins. A mode only says how bright the room is; a skin is a whole
// palette with a decoration of its own, and it carries the mode it was drawn for (Taras, 2026-09-19).
export type Theme = 'light' | 'dark' | 'system' | 'night' | 'cyber' | 'paws' | 'forest' | 'season';
const KEY = roleKey('lyra.theme');   // the skin picker lives in the portal too, and it is not the therapist's

/** Which of the three modes a skin lives in — a skin is not asked about system preference. */
export const SKIN_MODE: Partial<Record<Theme, 'light' | 'dark'>> = {
  night: 'dark', cyber: 'dark', paws: 'light', forest: 'light', season: 'light',
};
export const THEMES: Theme[] = ['system', 'light', 'dark', 'night', 'cyber', 'forest', 'season', 'paws'];

export type Season = 'spring' | 'summer' | 'autumn' | 'winter';
/** The season where the person is, by the calendar: March–May is spring (in the north, where the product lives). */
export function seasonOf(now = new Date()): Season {
  return (['winter', 'winter', 'spring', 'spring', 'spring', 'summer', 'summer', 'summer', 'autumn', 'autumn', 'autumn', 'winter'] as const)[now.getMonth()];
}

/**
 * The name the stylesheet knows a skin by. «Пори року» is one choice and four skins: it is whichever
 * season it is, so the name written on the document — and sent to a connected app — is the season's.
 */
export function skinName(theme: Theme): string {
  if (!SKIN_MODE[theme]) return '';
  return theme === 'season' ? seasonOf() : theme;
}

export function readTheme(): Theme {
  try {
    const v = localStorage.getItem(KEY) as Theme | null;
    if (v && THEMES.includes(v)) return v;
  } catch { /* ignore */ }
  return 'system';
}

// Screens that pass the theme on — the embedded companion app above all — have to hear about a change.
const listeners = new Set<() => void>();

export function subscribeTheme(listener: () => void) {
  listeners.add(listener);
  return () => { listeners.delete(listener); };
}

export function applyTheme(theme: Theme) {
  try { localStorage.setItem(KEY, theme); } catch { /* ignore */ }
  const root = document.documentElement;
  const skin = SKIN_MODE[theme];
  if (skin) {
    root.setAttribute('data-skin', skinName(theme));
    root.setAttribute('data-theme', skin);
  } else {
    root.removeAttribute('data-skin');
    if (theme === 'system') root.removeAttribute('data-theme');
    else root.setAttribute('data-theme', theme);
  }
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.setAttribute('content', getComputedStyle(root).getPropertyValue('--navy').trim() || '#092732');
  listeners.forEach((l) => l());
}

/** The current choice, redrawing whoever asks when it changes. */
export function useTheme(): Theme {
  return useSyncExternalStore(subscribeTheme, readTheme, () => 'system' as Theme);
}

/**
 * `system` is not something that can be drawn: whoever paints — the embedded app, the living ground
 * behind the portal — needs to know which of the two rooms it is in.
 */
export function resolveMode(theme: Theme): 'light' | 'dark' {
  return SKIN_MODE[theme]
    ?? (theme === 'system'
      ? (window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')
      : (theme as 'light' | 'dark'));
}
