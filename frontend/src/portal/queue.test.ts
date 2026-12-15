// The queue's count and the queue's rows must never disagree. Two surfaces showing different numbers
// for the same data read as a bug even when both are defensible, which is why there is exactly one
// function that answers "how much is left today" (Taras, 2026-09-19: "проекцію і сьогодні дублюється").
import { describe, expect, it } from 'vitest';
import { queueLeft, type Portal } from './api';

const TODAY = '2026-09-19';

function portal(over: Partial<Portal> = {}): Portal {
  return {
    client_id: 1, client_name: 'Ніна', therapist_name: 'Олена', lang: 'uk', today: TODAY, messages_unread: 0, reply_hours: '9–19',
    homework: [], pending_measures: [], measures: [], checkins: [], appointments: [], documents: [],
    habits: [], journal: [], safety_plan: { sections: {} } as Portal['safety_plan'],
    schedule: { self_change: true, window_hours: 24, upcoming: [], past: [], packages: [] },
    methods: [], apps: [], closed: null,
    stats: { active_days_30: 0, tasks_done: 0, tasks_total: 0, journal_count: 0 },
    ...over,
  };
}
const task = (id: number, done: string | null = null) => ({ id, text: `task ${id}`, due_on: null, done_at: done, reflection: '' });

describe('queueLeft', () => {
  it('counts the check-in as a thing to do until it is done', () => {
    expect(queueLeft(portal())).toBe(1);
    expect(queueLeft(portal({ checkins: [{ id: 1, mood: 4, note: '', tags: [], at: `${TODAY}T18:00:00Z` }] }))).toBe(0);
  });

  it('counts yesterday\'s check-in as not done today', () => {
    expect(queueLeft(portal({ checkins: [{ id: 1, mood: 4, note: '', tags: [], at: '2026-09-18T18:00:00Z' }] }))).toBe(1);
  });

  it('counts open tasks and questionnaires, never the finished ones', () => {
    const p = portal({
      homework: [task(1), task(2), task(3, `${TODAY}T10:00:00Z`)],
      pending_measures: [{ id: 9, instrument: 'phq9', requested_at: `${TODAY}T08:00:00Z` }],
    });
    expect(queueLeft(p)).toBe(2 + 1 + 1);
  });

  it('never counts a task that belongs to a method: it lives on the method screen', () => {
    const p = portal({
      homework: [task(1), task(2)],
      methods: [{
        run_id: 5, title: 'Кайзен', summary: '', kind: 'marathon', status: 'active',
        started_on: TODAY, days: 21, day: 1, habit_ids: [], steps: [{ day: 1, homework_id: 2 }],
      }],
    });
    expect(queueLeft(p)).toBe(1 + 1);
  });
});
