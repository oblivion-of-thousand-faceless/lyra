// The one piece of the conversation that is pure: what happens when two sources of the same thread
// arrive out of order. See `mergeRows`.
import { describe, expect, it } from 'vitest';
import { mergeRows } from './Chat';
import type { Message } from '@/lib/types';

const m = (id: number): Message =>
  ({ id, client_id: 1, sender: 'client', body: `#${id}`, sent_at: '2026-09-19T10:00:00Z', read_at: null }) as Message;

describe('mergeRows', () => {
  it('keeps the thread in id order when the poll answers after the stream', () => {
    const live = mergeRows([m(98), m(99)], [m(101)]);
    const caught = mergeRows(live, [m(100), m(101)]);
    expect(caught.map((x) => x.id)).toEqual([98, 99, 100, 101]);
  });

  it('never duplicates a message and hands back the same array when there is nothing new', () => {
    const rows = mergeRows([m(1), m(2)], [m(2)]);
    expect(rows.map((x) => x.id)).toEqual([1, 2]);
    const again = mergeRows(rows, [m(1), m(2)]);
    expect(again).toBe(rows);
  });
});
