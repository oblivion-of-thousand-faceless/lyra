// The portal talks only to /api/portal/{token}, with no session and no CSRF. "Today" is the local date on the client's device.
import { createContext, useContext } from 'react';
import type { Habit, Instrument, JournalEntry, Lang, SafetyPlan } from '../lib/types';
import { todayISO } from '../lib/format';
import { dayInZone } from '../lib/tz';

export interface Portal {
  client_id: number; client_name: string; therapist_name: string; lang: Lang; today: string; messages_unread: number; reply_hours: string;
  /** The practice's time zone: every hour on these screens was planned in it. */
  zone?: string;
  homework: { id: number; text: string; due_on: string | null; done_at: string | null; reflection: string; created_by?: 'therapist' | 'client' }[];
  pending_measures: { id: number; instrument: string; requested_at: string }[];
  /** What the client already filled in, with the score — their own trajectory, without the risk flag. */
  measures: { id: number; instrument: string; score: number; band: string; filled_at: string }[];
  checkins: { id: number; mood: number; note: string; tags: string[]; at: string }[];
  appointments: { id: number; starts_at: string; ends_at: string; kind: string; location: string }[];
  /** The whole schedule from the client's side: what is coming, what has been, and what was paid for. */
  schedule: {
    self_change: boolean;
    window_hours: number;
    upcoming: ScheduleRow[];
    past: ScheduleRow[];
    packages: { id: number; total: number; used: number; left: number; note: string; expires_on: string | null }[];
  };
  documents: { id: number; filename: string; mime: string; size: number }[];
  /** Only the habits a therapist's own method prescribes: the portal has no habit tracker of its own. */
  habits: Habit[]; journal: JournalEntry[]; safety_plan: SafetyPlan;
  methods: PortalMethod[];
  apps: { code: string; name: string; tab?: string; summary: string; status: string; days_left: number | null; program?: { name: string; day: number; length: number; today?: { done: number; required: number } };
    /** The same, in the shape the app itself chose and in its own words — what the card is drawn from. */
    card?: AppCard | null }[];
  closed: { at: string; note: string; plan: string } | null;
  quote?: Quote | null;
  stats: { active_days_30: number; tasks_done: number; tasks_total: number; journal_count: number };
}

/** The day's line. Both languages travel, because the portal's language can change while it is open. */
export interface Quote {
  code: string; uk: string; en: string; author_uk: string; author_en: string; theme: string;
  reaction: 'like' | 'dislike' | null;
  /** Today's one swap is spent. */
  swapped?: boolean;
}

/** A connected app's card on the person's day. Labels are templates: `{at}`, `{of}`, `{done}`, `{required}`. */
export interface AppCard {
  title: string;
  step?: { at: number; of: number; label: { uk: string; en: string } };
  today?: { done: number; required: number; label: { uk: string; en: string } };
}

export interface ScheduleRow {
  id: number; starts_at: string; ends_at: string; status: string; kind: string; location: string;
  self_change_until: string | null; can_change: boolean;
  request?: { id: number; kind: string; proposed_at: string; note: string };
}

export interface PortalMethod {
  run_id: number; title: string; summary: string; kind: string; status: 'active' | 'paused' | 'done';
  started_on: string; days: number; day: number; habit_ids: number[]; steps: { day: number; homework_id: number | null }[];
}

// guarded so the pure helpers below can be unit-tested without a document
export const token = typeof location === 'undefined' ? '' : decodeURIComponent(location.pathname.split('/c/')[1] || '');
export const base = `/api/portal/${encodeURIComponent(token)}`;

/**
 * A failed portal call, carrying what the server said.
 *
 * `throw new Error(String(res.status))` lost the difference between "this link does not work" and "the
 * network did not answer" — and the screen treated every failure as the first, so one flaky moment told
 * a person their access had been taken away.
 */
export class PortalError extends Error {
  constructor(readonly status: number, readonly detail = '') {
    super(detail || `HTTP ${status}`);
  }
}

export async function call<T>(method: string, path: string, body?: unknown): Promise<T> {
  const sep = path.includes('?') ? '&' : '?';
  let res: Response;
  try {
    res = await fetch(`${base}${path}${sep}today=${todayISO()}`, {
      method, credentials: 'omit', headers: body ? { 'Content-Type': 'application/json' } : {}, body: body ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new PortalError(0, 'offline');   // no network at all: a separate case from any answer
  }
  if (!res.ok) {
    let detail = '';
    try { detail = ((await res.json()) as { detail?: string }).detail ?? ''; } catch { /* not JSON */ }
    throw new PortalError(res.status, detail);
  }
  if (res.status === 204) return null as T;
  return res.json();
}

export interface Ctx {
  data: Portal; reload: () => Promise<void>; instruments: Instrument[];
  /** The questionnaire catalogue could not be fetched: a pending one cannot be opened right now. */
  noInstruments?: boolean;
  today: string; openSafety: () => void; openMethod: (runId: number) => void;
}

/** Habits and tasks that came from a method: we do not show them in the lists — they live on the program screen. */
export function methodOwned(data: Portal) {
  const habits = new Set<number>(), homework = new Set<number>();
  data.methods.filter((m) => m.status !== 'done').forEach((m) => {
    m.habit_ids.forEach((id) => habits.add(id));
    m.steps.forEach((s) => { if (s.homework_id) homework.add(s.homework_id); });
  });
  return { habits, homework };
}
/**
 * How much is still waiting today. One function, so the queue's own header and anything that counts it
 * elsewhere can never disagree — a second list that shows a different number reads as a bug even when
 * both numbers are "right".
 */
export function queueLeft(data: Portal, today: string = data.today) {
  const owned = methodOwned(data);
  const tasks = data.homework.filter((h) => !owned.homework.has(h.id) && !h.done_at).length;
  const checkedIn = data.checkins.some((c) => dayInZone(new Date(c.at)) === today);
  return tasks + data.pending_measures.length + (checkedIn ? 0 : 1);
}

export const PortalContext = createContext<Ctx | null>(null);
export const usePortal = () => useContext(PortalContext)!;
