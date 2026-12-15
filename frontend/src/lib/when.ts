// How long until the appointment — in words, not as a timer. A pure function, so it can be tested.
export type Until =
  | { kind: 'now' }
  | { kind: 'minutes'; m: number }
  | { kind: 'hours'; h: number; m: number }
  | { kind: 'later' }
  | { kind: 'past' };

export function until(startsAt: string, endsAt: string | null, now: Date = new Date()): Until {
  const start = new Date(startsAt).getTime(), t = now.getTime();
  const end = endsAt ? new Date(endsAt).getTime() : start + 50 * 60_000;
  if (t >= start && t < end) return { kind: 'now' };
  if (t >= end) return { kind: 'past' };
  const min = Math.round((start - t) / 60_000);
  if (min < 60) return { kind: 'minutes', m: Math.max(1, min) };
  if (min < 12 * 60) return { kind: 'hours', h: Math.floor(min / 60), m: min % 60 };
  return { kind: 'later' };
}
