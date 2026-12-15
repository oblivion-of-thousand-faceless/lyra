// Which way a goal is moving. Ratings arrive oldest first, so the "latest" one is
// the end of the list, not the start: otherwise the metric reads the history backwards.
import type { GoalUpdate } from './types';

export type Trend = 'up' | 'down' | 'flat' | null;

export function goalTrend(updates: GoalUpdate[]): Trend {
  const last = updates.at(-1), prev = updates.at(-2);
  if (!last || !prev) return null;
  return last.score === prev.score ? 'flat' : last.score > prev.score ? 'up' : 'down';
}
