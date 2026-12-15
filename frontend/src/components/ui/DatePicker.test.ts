// What a person types into a date field.
//
// The native `<input type="date">` parsed this for us and gave nothing else back; now that the
// calendar is ours, the parsing is ours too — and a field that silently discards «21.09» is worse
// than the popup it replaced.
import { describe, expect, it } from 'vitest';
import { dayISO, parseDay, readTyped } from './DatePicker';

const near = '2026-09-15';

describe('readTyped', () => {
  it('reads the spellings people use', () => {
    expect(readTyped('21.09.2026', near)).toBe('2026-09-21');
    expect(readTyped('21/09/2026', near)).toBe('2026-09-21');
    expect(readTyped('21-09-2026', near)).toBe('2026-09-21');
    expect(readTyped('21 9 2026', near)).toBe('2026-09-21');
    expect(readTyped('2026-09-21', near)).toBe('2026-09-21');
  });

  it('takes a two-digit year as this century', () => {
    expect(readTyped('21.09.26', near)).toBe('2026-09-21');
  });

  it('completes what is missing from the day already in the field', () => {
    // selecting the text and typing two digits is the commonest edit there is
    expect(readTyped('21', near)).toBe('2026-09-21');
    expect(readTyped('3.10', near)).toBe('2026-10-03');
  });

  it('refuses a day that does not exist', () => {
    expect(readTyped('31.02.2026', near)).toBeNull();
    expect(readTyped('32.01.2026', near)).toBeNull();
    expect(readTyped('10.13.2026', near)).toBeNull();
    expect(readTyped('', near)).toBeNull();
    expect(readTyped('завтра', near)).toBeNull();
  });
});

describe('readTyped: when the head is a year and when it is a day', () => {
  it('swaps only for a four-digit head that is actually a year', () => {
    expect(readTyped('2026-09-21', near)).toBe('2026-09-21');
    // the test used to be on the *length* of the whole string, so «21-09-2026» — the spelling the
    // field accepts — swapped, and so did anything else eight characters long with a head over 31
    expect(readTyped('21-09-2026', near)).toBe('2026-09-21');
    // and a four-digit head that is not a year is a day, padded: «0026» is the twenty-sixth
    expect(readTyped('0026-09-21', near)).toBe('2021-09-26');
  });

  it('leaves a two-digit head as the day, which is how «26.09.21» is read here', () => {
    expect(readTyped('26.09.21', near)).toBe('2021-09-26');
  });

  it('never swaps something that is not three parts', () => {
    expect(readTyped('2026-09', near)).toBeNull();   // day 2026 does not exist
  });
});

describe('parseDay', () => {
  it('reads a day at local midnight, never as UTC', () => {
    // `new Date('2026-09-21')` is midnight UTC, which is the 20th anywhere west of Greenwich
    const d = parseDay('2026-09-21')!;
    expect(d.getFullYear()).toBe(2026);
    expect(d.getMonth()).toBe(8);
    expect(d.getDate()).toBe(21);
  });

  it('round-trips through dayISO', () => {
    expect(dayISO(parseDay('2026-01-01')!)).toBe('2026-01-01');
    expect(dayISO(parseDay('2026-12-31')!)).toBe('2026-12-31');
  });

  it('refuses anything that is not a day', () => {
    expect(parseDay('2026-09')).toBeNull();
    expect(parseDay('')).toBeNull();
    expect(parseDay('2026-13-01')).toBeNull();
  });
});
