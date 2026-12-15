// Offline queue for quick captures: a paper notepad works on the subway — so must the app.
// A capture that could not be sent goes into IndexedDB with its own uuid and
// syncs the moment the network comes back. The uuid makes retrying safe.
import { get, set } from 'idb-keyval';
import { api, ApiError } from './api';
import type { Note, PendingNote, NoteKind } from './types';

const QUEUE_KEY = 'lyra.noteQueue';
const DRAFT_KEY = 'lyra.captureDraft';
const listeners = new Set<(items: PendingNote[]) => void>();
// Who to tell when captures actually reach the server. Without this the queue emptied and the screen
// showed nothing: the row marked "waiting for network" disappeared at the moment the note arrived, and
// only a reload brought it back as a real note — the therapist watched their note vanish exactly while
// they were checking that nothing had been lost.
const flushed = new Set<(n: number) => void>();
let cache: PendingNote[] | null = null;

async function read(): Promise<PendingNote[]> {
  if (cache) return cache;
  try { cache = (await get<PendingNote[]>(QUEUE_KEY)) ?? []; } catch { cache = []; }
  return cache;
}
async function write(items: PendingNote[]) {
  cache = items;
  try { await set(QUEUE_KEY, items); } catch { /* private mode — stays in memory */ }
  listeners.forEach((fn) => fn(items));
}

export function uuid(): string {
  if (crypto.randomUUID) return crypto.randomUUID();
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    return (c === 'x' ? r : (r & 0x3) | 0x8).toString(16);
  });
}

export const offline = {
  pending: read,
  subscribe(fn: (items: PendingNote[]) => void) { listeners.add(fn); return () => { listeners.delete(fn); }; },
  /** Called with how many captures the server accepted, whenever a flush lands some. */
  onFlush(fn: (n: number) => void) { flushed.add(fn); return () => { flushed.delete(fn); }; },

  async saveNote(text: string, client_id: number | null = null, kind: NoteKind = 'note'): Promise<{ note?: Note; pending?: PendingNote }> {
    const item: PendingNote = { client_uuid: uuid(), text, captured_at: new Date().toISOString(), client_id, kind };
    try {
      return { note: await api.createNote(item) };
    } catch (err) {
      if (!(err instanceof ApiError) || err.status !== 0) throw err;
      await write([...(await read()), item]);
      return { pending: item };
    }
  },

  async removePending(client_uuid: string) {
    await write((await read()).filter((i) => i.client_uuid !== client_uuid));
  },

  /**
   * Flush the queue as one batch; an item is removed only after the server confirms it.
   *
   * A rejected item stays. It used to be counted as done and deleted with nothing but a
   * `console.warn`: a note captured on the metro, refused on arrival because the client it was
   * attached to had been archived meanwhile, disappeared from the queue, from the screen and from
   * the server at once. The reason is kept on the item so the row says so instead of claiming to be
   * waiting for a network that is already back, and the next flush tries it again.
   */
  async flush(): Promise<number> {
    const items = await read();
    if (!items.length || !navigator.onLine) return 0;
    let results;
    try { results = await api.createNotesBatch(items); } catch { return 0; }
    const done = new Set(results.filter((r) => r.note).map((r) => r.client_uuid));
    const refused = new Map(results.filter((r) => r.error).map((r) => [r.client_uuid, r.error as string]));
    await write((await read())
      .filter((i) => !done.has(i.client_uuid))
      .map((i) => (refused.has(i.client_uuid) ? { ...i, error: refused.get(i.client_uuid) } : i)));
    if (done.size) flushed.forEach((fn) => fn(done.size));
    return done.size;
  },

  draft: {
    get: () => { try { return localStorage.getItem(DRAFT_KEY) || ''; } catch { return ''; } },
    set: (text: string) => { try { if (text) localStorage.setItem(DRAFT_KEY, text); else localStorage.removeItem(DRAFT_KEY); } catch { /* ignore */ } },
  },
};

if (typeof window !== 'undefined') window.addEventListener('online', () => { offline.flush(); });
