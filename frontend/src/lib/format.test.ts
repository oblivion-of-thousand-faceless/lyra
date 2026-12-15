// The one conversion in the product that is easy to get wrong by one, and did: an ISO weekday
// (1 = Monday) against a table that is 0-based and Monday-first.
import { describe, expect, it } from 'vitest';
import { weekdayShort } from './format';
import { translate } from './i18n';

const t = (key: string) => translate('uk', key);

describe('weekdayShort', () => {
  it('names every ISO day, Monday through Sunday, each exactly once', () => {
    const names = [1, 2, 3, 4, 5, 6, 7].map((d) => weekdayShort(t, d));
    expect(names).toEqual(['пн', 'вт', 'ср', 'чт', 'пт', 'сб', 'нд']);
    expect(new Set(names).size).toBe(7);
  });

  it('never renders a raw key', () => {
    for (const d of [1, 2, 3, 4, 5, 6, 7]) expect(weekdayShort(t, d)).not.toContain('weekday.short');
  });
});
