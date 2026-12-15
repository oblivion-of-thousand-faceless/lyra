// "Quiet": one switch that turns off everything that moves on its own.
//
// WCAG 2.2.2 asks for a visible way to stop motion that a person did not start, and `prefers-reduced-
// motion` only covers people who have set it at the system level. Plenty of people want a calm screen
// on one particular evening without changing their operating system — in a product for therapy, that
// is not a rare case.
import { useSyncExternalStore } from 'react';
import { roleKey } from './keys';

const KEY = roleKey('lyra.quiet');
const listeners = new Set<() => void>();

export function quietBackground(): boolean {
  try { return localStorage.getItem(KEY) === '1'; } catch { return false; }
}

export function setQuiet(on: boolean) {
  try { localStorage.setItem(KEY, on ? '1' : '0'); } catch { /* private mode */ }
  document.documentElement.toggleAttribute('data-quiet', on);
  listeners.forEach((l) => l());
}

function subscribe(l: () => void) {
  listeners.add(l);
  return () => { listeners.delete(l); };
}

export function useQuiet(): boolean {
  return useSyncExternalStore(subscribe, quietBackground, () => false);
}
