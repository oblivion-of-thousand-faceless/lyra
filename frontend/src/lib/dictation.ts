// Therapist dictation in the browser. The client's voice is never recorded —
// this is speech recognition for the person running the practice, and it leaves no audio behind.
// Chrome cuts continuous recognition off after a pause — while the button is active,
// recognition restarts itself; the interim text is visible before the final one.
import { useCallback, useEffect, useRef, useState } from 'react';

type Rec = { lang: string; continuous: boolean; interimResults: boolean; start: () => void; stop: () => void; abort: () => void;
  onresult: ((e: { resultIndex: number; results: { isFinal: boolean; 0: { transcript: string } }[] }) => void) | null;
  onend: (() => void) | null; onerror: ((e: { error?: string }) => void) | null };

export function useDictation(lang: string, onText: (t: string) => void) {
  const Rec = (window as unknown as { SpeechRecognition?: unknown; webkitSpeechRecognition?: unknown }).SpeechRecognition
    ?? (window as unknown as { webkitSpeechRecognition?: unknown }).webkitSpeechRecognition;
  const ref = useRef<Rec | null>(null);
  const want = useRef(false);
  const [active, setActive] = useState(false);
  const [interim, setInterim] = useState('');
  const onTextRef = useRef(onText);
  useEffect(() => { onTextRef.current = onText; }, [onText]);

  // how many times in a row the engine has failed; resets the moment it produces anything
  const fails = useRef(0);

  const start = useCallback(() => {
    if (!Rec) return;
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const r: Rec = new (Rec as any)();
    r.lang = lang === 'uk' ? 'uk-UA' : 'en-US'; r.continuous = true; r.interimResults = true;
    r.onresult = (e) => {
      let live = '';
      for (let i = e.resultIndex; i < e.results.length; i++) {
        const text = e.results[i][0].transcript.trim();
        if (e.results[i].isFinal) { if (text) onTextRef.current(text); } else live += text + ' ';
      }
      setInterim(live.trim());
      fails.current = 0;   // the engine is answering again
    };
    // A restart is how continuous dictation survives the engine's own pauses, so `onend` starts again
    // — but an error that repeats (a dropped network, above all) made that a tight loop with nothing
    // slowing it down. Each failure in a row waits longer, and a run of them gives up rather than
    // spinning: a therapist dictating on a bad connection should get a stopped button, not a hot tab.
    r.onend = () => {
      ref.current = null; setInterim('');
      if (!want.current) { setActive(false); return; }
      if (fails.current === 0) { start(); return; }
      if (fails.current > 5) { want.current = false; setActive(false); return; }
      window.setTimeout(() => { if (want.current) start(); }, 500 * 2 ** (fails.current - 1));
    };
    r.onerror = (e) => {
      if (e.error === 'not-allowed' || e.error === 'service-not-allowed') { want.current = false; setActive(false); return; }
      if (e.error !== 'no-speech' && e.error !== 'aborted') fails.current += 1;
    };
    r.start(); ref.current = r; setActive(true);
  }, [Rec, lang]);

  const toggle = useCallback(() => {
    if (want.current) { want.current = false; ref.current?.stop(); setActive(false); setInterim(''); return; }
    want.current = true; start();
  }, [start]);
  useEffect(() => () => { want.current = false; ref.current?.abort(); }, []);
  return { supported: !!Rec, active, interim, toggle };
}
