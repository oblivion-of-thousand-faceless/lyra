// Messages dock state: whether it is expanded and which conversation is open. It lives outside React
// so that "Write" from any screen opens the conversation in the dock, and it survives navigation
// between pages through localStorage.
import { useSyncExternalStore } from 'react';

type DockState = { open: boolean; clientId: number };
const KEY = 'lyra.dock';
const read = (): DockState => {
  try { return { open: localStorage.getItem(`${KEY}.open`) === '1', clientId: Number(localStorage.getItem(`${KEY}.client`) || 0) }; }
  catch { return { open: false, clientId: 0 }; }
};

let state = read();
const listeners = new Set<() => void>();

export const dock = {
  get: () => state,
  set(patch: Partial<DockState>) {
    state = { ...state, ...patch };
    try { localStorage.setItem(`${KEY}.open`, state.open ? '1' : '0'); localStorage.setItem(`${KEY}.client`, String(state.clientId)); } catch { /* private mode */ }
    listeners.forEach((l) => l());
  },
  subscribe(l: () => void) { listeners.add(l); return () => { listeners.delete(l); }; },
};

export function useDock(): DockState {
  return useSyncExternalStore(dock.subscribe, dock.get, dock.get);
}

/** The dock only exists on a wide screen: on a phone a conversation gets its own screen. */
export const dockFits = () => typeof window !== 'undefined' && window.matchMedia('(min-width: 768px)').matches;

/** A single "write to a person" action: the dock on desktop, a page on a phone. */
export function openConversation(clientId: number, nav: (to: string) => void) {
  if (dockFits()) dock.set({ open: true, clientId });
  else nav(`/messages/${clientId}`);
}
