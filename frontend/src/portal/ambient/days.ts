// What the living ground is told about a person: how many of the last thirty days they showed up for,
// and a number that is theirs — nothing else, and nothing that can be read back off the screen.
import { dayInZone } from '../../lib/tz';
import type { Portal } from '../api';

/** Distinct days, in the practice's own calendar, with a check-in or a journal entry — thirty at most. */
export function activeDays(data: Pick<Portal, 'checkins' | 'journal'>, today: string): number {
  const from = new Date(`${today}T12:00:00`);
  from.setDate(from.getDate() - 29);
  const first = `${from.getFullYear()}-${`${from.getMonth() + 1}`.padStart(2, '0')}-${`${from.getDate()}`.padStart(2, '0')}`;
  const days = new Set<string>();
  for (const c of data.checkins) days.add(dayInZone(new Date(c.at)));
  for (const e of data.journal) days.add(dayInZone(new Date(e.at)));
  let n = 0;
  days.forEach((d) => { if (d >= first && d <= today) n += 1; });
  return Math.min(30, n);
}

/** The same person sees the same constellation every visit: the seed comes from who they are. */
export function seedOf(name: string): number {
  let h = 2166136261;
  for (let i = 0; i < name.length; i++) { h ^= name.charCodeAt(i); h = Math.imul(h, 16777619); }
  return (h >>> 0) % 1000003 + 1;
}
