// The therapist's time zone against the browser's. The tests deliberately run in Madrid (see npm test):
// it was the gap between those two zones that kept breaking times while nobody tested for it.
import { describe, expect, it, beforeEach } from 'vitest';
import { dayInZone, dayStart, fromZone, getZone, inZone, setZone } from './tz';
import { fmtRelativeDay, fmtTime, todayISO } from './format';

const t = (k: string) => k;

describe('пояс терапевта', () => {
  beforeEach(() => setZone('Europe/Kyiv'));

  it('показує київську годину, а не браузерну', () => {
    expect(fmtTime('2026-09-09T10:00:00Z', 'uk')).toBe('13:00');
  });

  it('не псує час із двадцять четвертою хвилиною', () => {
    // "hour12: false" prints midnight as 24:00, and the string-replacement patch
    // turned 13:24 into 13:00 — this is exactly that case
    expect(fmtTime('2026-09-09T10:24:05Z', 'uk')).toBe('13:24');
    expect(fmtTime('2026-09-09T21:24:00Z', 'uk')).toBe('00:24');
  });

  it('опівночі за Києвом день уже наступний', () => {
    const midnight = new Date('2026-09-08T21:00:00Z');
    expect(fmtTime(midnight.toISOString(), 'uk')).toBe('00:00');
    expect(dayInZone(midnight)).toBe('2026-09-09');
  });

  it('перетворює стінний час назад у мить, з літнім часом і без', () => {
    expect(fromZone('2026-09-09T14:00')).toBe('2026-09-09T11:00:00.000Z');
    expect(fromZone('2026-01-15T14:00')).toBe('2026-01-15T12:00:00.000Z');
  });

  it('«сьогодні» рахується по календарю терапевта', () => {
    const now = new Date();
    expect(fmtRelativeDay(now.toISOString(), 'uk', t)).toBe('common.today');
    expect(todayISO()).toBe(dayInZone(now));
    expect(dayStart(dayInZone(now)).getDate()).toBe(Number(dayInZone(now).slice(8)));
  });

  it('без налаштувань працює пояс браузера, і вихід його скидає', () => {
    setZone(null);
    expect(getZone()).toBe(Intl.DateTimeFormat().resolvedOptions().timeZone);
    setZone('   ');
    expect(getZone()).toBe(Intl.DateTimeFormat().resolvedOptions().timeZone);
  });

  it('невідомий момент не валить перетворення', () => {
    expect(inZone(new Date('нісенітниця')).getTime()).toBeNaN();
  });
});
