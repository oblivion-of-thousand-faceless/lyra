// Ordering of goal ratings. The backend returns them oldest first, and that is exactly where
// the overview metric got it wrong: it took the first rating as the current one and inverted the trend.
import { describe, expect, it } from 'vitest';
import { goalTrend } from './goals';
import type { GoalUpdate } from './types';

const u = (score: number, day: string): GoalUpdate =>
  ({ id: score, session_id: null, score, note: '', at: `2026-09-${day}T10:00:00Z`, by: 'therapist' });

describe('тренд цілі', () => {
  it('зростання рахується від останньої оцінки до передостанньої', () => {
    expect(goalTrend([u(2, '01'), u(4, '05'), u(7, '09')])).toBe('up');
  });

  it('падіння теж', () => {
    expect(goalTrend([u(7, '01'), u(4, '05'), u(2, '09')])).toBe('down');
  });

  it('однакові оцінки — без змін', () => {
    expect(goalTrend([u(5, '01'), u(5, '09')])).toBe('flat');
  });

  it('однієї оцінки замало, щоб говорити про напрямок', () => {
    expect(goalTrend([u(5, '01')])).toBeNull();
    expect(goalTrend([])).toBeNull();
  });
});
