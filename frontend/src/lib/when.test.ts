import { describe, expect, it } from 'vitest';
import { until } from './when';

const at = (iso: string) => new Date(iso);

describe('скільки до зустрічі', () => {
  it('за хвилини — хвилинами, за години — годинами з хвилинами', () => {
    expect(until('2026-09-14T11:00:00Z', null, at('2026-09-14T10:35:00Z'))).toEqual({ kind: 'minutes', m: 25 });
    expect(until('2026-09-14T13:20:00Z', null, at('2026-09-14T10:35:00Z'))).toEqual({ kind: 'hours', h: 2, m: 45 });
  });

  it('під час зустрічі — «триває», після — «минула»', () => {
    expect(until('2026-09-14T10:00:00Z', '2026-09-14T10:50:00Z', at('2026-09-14T10:20:00Z'))).toEqual({ kind: 'now' });
    expect(until('2026-09-14T10:00:00Z', '2026-09-14T10:50:00Z', at('2026-09-14T11:00:00Z'))).toEqual({ kind: 'past' });
  });

  it('без кінця вважаємо пʼятдесят хвилин', () => {
    expect(until('2026-09-14T10:00:00Z', null, at('2026-09-14T10:49:00Z'))).toEqual({ kind: 'now' });
  });

  it('далі за дванадцять годин — просто «пізніше»: там важлива дата, не відлік', () => {
    expect(until('2026-09-15T09:00:00Z', null, at('2026-09-14T10:00:00Z'))).toEqual({ kind: 'later' });
  });

  it('менше ніж хвилина — усе ще хвилина, не нуль', () => {
    expect(until('2026-09-14T10:00:20Z', null, at('2026-09-14T10:00:00Z'))).toEqual({ kind: 'minutes', m: 1 });
  });
});
