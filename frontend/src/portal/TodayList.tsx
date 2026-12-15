// Everything the client can do today in one column: tasks from the therapist and a questionnaire
// they were sent. One line per action with a tap target on the left and a chip that says where it
// came from — instead of cards of equal weight (research 8). Habits are not here: a habit belongs to
// the method app, and the method is a separate application (Taras, 2026-09-19).
import { useState } from 'react';
import { clsx } from 'clsx';
import { IconCheck } from '../components/icons/Icons';
import { useT } from '../lib/i18n';
import { fmtDate } from '../lib/format';
import { dayInZone } from '../lib/tz';
import { Button } from '../components/ui/Button';
import { Textarea } from '../components/ui/Field';
import { call, methodOwned, usePortal } from './api';

type Row =
  | { kind: 'task'; id: number; title: string; due: string | null; done: boolean }
  | { kind: 'measure'; id: number; title: string };

export function TodayList({ onMeasure }: { onMeasure: (id: number, instrument: string) => void }) {
  const { t, lang } = useT();
  const { data, reload, today, instruments, noInstruments } = usePortal();
  const [sending, setSending] = useState<Set<number>>(new Set());
  const [reflecting, setReflecting] = useState(0);
  const [reflection, setReflection] = useState('');
  const owned = methodOwned(data);

  // programme rules and steps stay on the programme screen — here they would be a second copy
  const rows: Row[] = [];
  // a task ticked today stays in the list, struck through: a line that simply vanishes reads as a loss.
  // "today" is the day where the person is, not in UTC — otherwise a task ticked in the evening
  // disappears the moment the clock passes midnight in Greenwich
  data.homework.filter((h) => !owned.homework.has(h.id) && (!h.done_at || dayInZone(new Date(h.done_at)) === today))
    .forEach((h) => rows.push({ kind: 'task', id: h.id, title: h.text, due: h.due_on, done: !!h.done_at }));
  data.pending_measures.forEach((m) => {
    const inst = instruments.find((i) => i.code === m.instrument);
    rows.push({ kind: 'measure', id: m.id, title: inst?.title[lang] ?? m.instrument });
  });

  const doneCount = rows.filter((r) => r.kind !== 'measure' && r.done).length;

  // The circle is pressed when the task is done and expanded when it is asking for a word: one
  // control, two honest states. `aria-pressed="false"` on a circle that opens a textarea promises a
  // toggle that does not happen.
  //
  // a tick can be taken back. The handler used to return `undefined` when the row was already done,
  // while the control still said `aria-pressed="true"` — a toggle that promises two directions and has
  // one. The endpoint is a toggle; only the screen refused.
  const finishTask = async (id: number, refl?: string) => {
    // One tap per task until the list has been read back. The endpoint is a toggle, and there is no
    // optimistic tick, so the row still looks undone while the server already has it done — a second
    // tap in that window puts it back and clears what was typed. The guard therefore has to cover the
    // reload, not only the request, and it is per task so a second task is not silently dropped.
    if (sending.has(id)) return;
    setSending((s) => new Set(s).add(id));
    try {
      await call('POST', `/homework/${id}/toggle`, refl ? { reflection: refl } : undefined);
    } catch {
      /* the list below is re-read either way, so the truth comes back from the server */
    } finally {
      setReflecting(0); setReflection('');
      await reload();
      setSending((s) => { const next = new Set(s); next.delete(id); return next; });
    }
  };

  // the list lives inside the queue card now: no card of its own, no second header — one place, one
  // frame. With nothing in it, it draws nothing: the card's own header says «лишилась 1 справа», and
  // a sentence under it explaining what would appear here is the interface explaining itself.
  if (!rows.length) return null;

  return (
    <>
      <div className="divide-y divide-line">
        {rows.map((r) => (
          <div key={`${r.kind}-${r.id}`} className="pad-row">
            <div className="flex items-start gap-3">
              {r.kind === 'measure' ? (
                <span className="mt-0.5 flex h-7 w-7 flex-none items-center justify-center pill bg-warning-soft text-[13px] font-bold text-warning">?</span>
              ) : (
                <button type="button" aria-label={r.title}
                  aria-pressed={r.done ? true : undefined}
                  aria-expanded={r.done ? undefined : reflecting === r.id}
                  onClick={() => (r.done ? finishTask(r.id) : setReflecting(reflecting === r.id ? 0 : r.id))}
                  className={clsx('mt-0.5 flex h-8 w-8 flex-none items-center justify-center pill border-2 transition-colors',
                    r.done ? 'border-success bg-success text-success-ink' : 'border-line-strong text-transparent hover:border-primary hover:text-primary/40')}>
                  <IconCheck size={16} />
                </button>
              )}
              <div className="min-w-0 flex-1">
                <div className={clsx('text-[15px] leading-snug', r.kind !== 'measure' && r.done && 'text-text-3 line-through')}>
                  {r.title}
                </div>
                {r.kind === 'task' && r.due && (
                  <div className="mt-1 text-[12px] text-text-3">{t('hw.due')} {fmtDate(r.due, lang)}</div>
                )}
              </div>
              {/* a questionnaire whose definition never arrived cannot be opened, and a button that
                  does nothing when pressed is worse than one that says why */}
              {r.kind === 'measure' && (noInstruments
                ? <span className="flex-none text-[12px] text-text-3">{t('measure.unavailable')}</span>
                : <Button size="sm" variant="accent" onClick={() => onMeasure(r.id, (data.pending_measures.find((m) => m.id === r.id)?.instrument) ?? '')}>{t('measure.fillNow')}</Button>
              )}
            </div>
            {r.kind === 'task' && reflecting === r.id && (
              <div className="mt-3 grid gap-2 slide-up">
                <Textarea rows={2} value={reflection} onChange={(e) => setReflection(e.target.value)} placeholder={t('portal.reflectionPlaceholder')} autoFocus />
                <div className="flex gap-2">
                  <Button variant="primary" onClick={() => finishTask(r.id, reflection)}>{t('common.done')}</Button>
                  <Button variant="ghost" onClick={() => { setReflecting(0); setReflection(''); }}>{t('common.cancel')}</Button>
                </div>
              </div>
            )}
          </div>
        ))}
      </div>
      {doneCount > 0 && <div className="pad-row text-[13px] text-text-3">{t('portal.doneToday', { count: doneCount })}</div>}
    </>
  );
}
