import { useEffect, useState, useSyncExternalStore } from 'react';
import { roleKey } from './keys';

// The therapist's time zone. The practice keeps its schedule in it, while the browser may sit elsewhere:
// a consultation taken from Madrid must not shift by an hour. The zone arrives with the settings,
// so until those load the browser's zone is used — it is the best guess we have.
// The zone also survives a reload: the settings arrive over the network, and until they do the calendar
// would draw every appointment an hour off and then jump — the worst kind of flicker on a schedule.
// The cabinet and the portal share an origin, so they must not share this key: a therapist who opened
// their own practice in this browser would otherwise hand their zone to every client portal opened in
// it afterwards — which is exactly how the same meeting read 13:30 to one of them and 12:30 to the
// other, with no way for either to notice. The scoping rule lives in `keys.ts`, once, for every key that
// holds somebody's choice; the name is exported because a storage key is an API, and two pieces of code
// that each spell out the string agree today and drift tomorrow.
export const ZONE_KEY = roleKey('lyra.zone');
const remembered = () => { try { return localStorage.getItem(ZONE_KEY); } catch { return null; } };
let zone: string | null = remembered();

// The zone arrives with the settings, after the first paint. Screens that place things by the clock —
// the calendar above all — must redraw when it does: otherwise the grid is drawn in one zone while a
// drag is read in another, and an appointment moved by an hour lands exactly where it started.
const listeners = new Set<() => void>();

export function setZone(z: string | null | undefined) {
  const next = z && z.trim() ? z : null;
  if (next === zone) return;
  zone = next;
  try {
    if (zone) localStorage.setItem(ZONE_KEY, zone);
    else localStorage.removeItem(ZONE_KEY);
  } catch { /* private mode: the browser zone is still a sane guess */ }
  listeners.forEach((l) => l());
}

export function subscribeZone(listener: () => void) {
  listeners.add(listener);
  return () => { listeners.delete(listener); };
}

export function getZone(): string {
  return zone ?? Intl.DateTimeFormat().resolvedOptions().timeZone;
}

// hourCycle: 'h23' renders midnight as "00" rather than "24" — otherwise we would have to patch it with a
// string replacement that breaks every time with a 24th minute (13:24 became 13:00).
const parts = (d: Date) => new Intl.DateTimeFormat('en-CA', {
  timeZone: getZone(), year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23',
}).format(d);

/** How far the therapist's zone is offset from UTC at this exact instant (DST included). */
function offsetMs(at: Date): number {
  return new Date(`${parts(at).replace(', ', 'T')}Z`).getTime() - at.getTime();
}

/**
 * The same instant, but carrying the wall-clock time of the therapist's zone — so date patterns stay simple.
 * A string without a "Z" reads as local, so date-fns then prints the Kyiv hour.
 */
export function inZone(d: Date): Date {
  try {
    // `Intl.format` throws on an invalid Date, and this is called with whatever a form field produced.
    // It does *not* throw on an hour that does not exist — the spring-forward gap is resolved silently,
    // an hour off, one day a year — so the NaN check below is about a malformed value, not about DST.
    const shifted = new Date(parts(d).replace(', ', 'T'));
    return Number.isNaN(shifted.getTime()) ? d : shifted;
  } catch {
    return d;
  }
}

/**
 * The other direction: the wall-clock time the therapist sees and types ("2026-09-09T14:00")
 * is turned back into an instant. The second approximation is only needed right at a DST boundary.
 */
export function fromZone(wallClock: string): string {
  const naive = new Date(`${wallClock.length === 16 ? `${wallClock}:00` : wallClock}Z`).getTime();
  if (Number.isNaN(naive)) return new Date(wallClock).toISOString();
  const once = naive - offsetMs(new Date(naive));
  return new Date(naive - offsetMs(new Date(once))).toISOString();
}

/** The date in the therapist's zone as `yyyy-MM-dd`: for "today / yesterday" comparisons. */
export function dayInZone(d: Date = new Date()): string {
  return parts(d).slice(0, 10);
}

/** The start of the day in the therapist's zone as a local date — the calendar grid thinks in wall-clock time. */
export function dayStart(day: string = dayInZone()): Date {
  return new Date(`${day}T00:00:00`);
}

/** Redraws the component when the therapist's zone becomes known or changes. */
export function useZone(): string {
  return useSyncExternalStore(subscribeZone, getZone, getZone);
}

/** Re-renders once a minute: «через 3 години» and «Добрий вечір» are true for a while, not for ever. */
export function useMinute(): number {
  const [n, setN] = useState(0);
  useEffect(() => { const id = window.setInterval(() => setN((x) => x + 1), 60_000); return () => window.clearInterval(id); }, []);
  return n;
}
