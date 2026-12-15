// Unsaved text does not disappear: the form draft lives in localStorage for as long as
// the form differs from the server state, and goes away once a save succeeds.
import { useCallback, useEffect, useRef, useState } from 'react';

export function readDraft<T>(key: string): T | null {
  try { return JSON.parse(localStorage.getItem(key) || 'null'); } catch { return null; }
}
export function writeDraft<T>(key: string, value: T | null) {
  try { if (value === null) localStorage.removeItem(key); else localStorage.setItem(key, JSON.stringify(value)); } catch { /* ignore */ }
}

/**
 * Form state with a draft and debounced autosave.
 * server — what came from the backend; save — how to persist it; dirty — whether the two differ.
 */
export function useAutosaveForm<T extends object>(key: string, server: T | undefined, save: (v: T) => Promise<T | void>, delay = 900) {
  const [value, setValue] = useState<T | undefined>(() => (server ? readDraft<T>(key) ?? server : undefined));
  const [status, setStatus] = useState<'idle' | 'dirty' | 'saving' | 'error'>('idle');
  const serverRef = useRef(server);
  const timer = useRef<number | null>(null);

  // first load from the server: with no draft around, take the server value
  useEffect(() => {
    if (server && !serverRef.current) {
      serverRef.current = server;
      setValue(readDraft<T>(key) ?? server);
    } else if (server) {
      serverRef.current = server;
    }
  }, [server, key]);

  const dirty = value !== undefined && serverRef.current !== undefined && JSON.stringify(value) !== JSON.stringify(serverRef.current);

  useEffect(() => {
    if (!value || !serverRef.current) return;
    if (!dirty) { writeDraft(key, null); setStatus((s) => (s === 'saving' ? s : 'idle')); return; }
    writeDraft(key, value);
    setStatus('dirty');
    if (timer.current) window.clearTimeout(timer.current);
    timer.current = window.setTimeout(async () => {
      setStatus('saving');
      try {
        const saved = await save(value);
        serverRef.current = (saved as T) ?? value;
        writeDraft(key, null);
        setStatus('idle');
      } catch {
        setStatus('error');
      }
    }, delay);
    return () => { if (timer.current) window.clearTimeout(timer.current); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [value]);

  const update = useCallback((patch: Partial<T>) => setValue((v) => (v ? { ...v, ...patch } : v)), []);
  const flush = useCallback(async () => {
    if (!value || !dirty) return;
    if (timer.current) window.clearTimeout(timer.current);
    setStatus('saving');
    try { const saved = await save(value); serverRef.current = (saved as T) ?? value; writeDraft(key, null); setStatus('idle'); }
    catch { setStatus('error'); }
  }, [value, dirty, save, key]);

  return { value, update, setValue, status, dirty, flush };
}
