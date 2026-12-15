// A marathon through the client's eyes: a card at the top of "Today" and the full program screen — the
// big day number, rules with checkboxes, the day's step, the grid of days. Tracking only, no editing
// (Taras, 2026-09-17: "he won't be able to make edits, only to track").
import { useState } from 'react';
import * as D from '@radix-ui/react-dialog';
import { clsx } from 'clsx';
import { IconCheck, IconChevron, IconClose } from '../components/icons/Icons';
import { useT } from '../lib/i18n';
import { fmtDate } from '../lib/format';
import { Bar } from '../components/ui/Charts';
import { Button } from '../components/ui/Button';
import { Card } from '../components/ui/Card';
import { Textarea } from '../components/ui/Field';
import { call, usePortal, type PortalMethod } from './api';

/** The program card on "Today": name, day, progress bar. A tap opens the program screen. */
export function MethodCard({ run, onOpen }: { run: PortalMethod; onOpen: () => void }) {
  const { t } = useT();
  return (
    <button type="button" onClick={onOpen} className="surface pad w-full min-w-0 text-left transition active:scale-[.99]">
      <div className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 truncate font-display text-[16px] font-bold">{run.title}</span>
        <IconChevron size={16} className="-rotate-90 ml-auto text-text-3" />
      </div>
      <div className="mt-2 flex min-w-0 items-center gap-3">
        <span className="flex-none font-display text-[15px] font-bold tabular-nums">{t('methods.run.day', { day: run.day, days: run.days })}</span>
        <Bar value={run.day} max={run.days} className="flex-1" tone={run.status === 'done' ? 'success' : 'primary'} />
      </div>
    </button>
  );
}

export function MethodScreen({ run, open, onClose }: { run: PortalMethod | null; open: boolean; onClose: () => void }) {
  const { t, lang } = useT();
  const { data, reload, today } = usePortal();
  const [sending, setSending] = useState<Set<number>>(new Set());
  const [busy, setBusy] = useState(false);
  const [reflecting, setReflecting] = useState<number | null>(null);
  const [reflection, setReflection] = useState('');
  if (!run) return null;

  const habits = data.habits.filter((h) => run.habit_ids.includes(h.id));
  const stepTasks = run.steps.map((s) => ({ day: s.day, hw: data.homework.find((h) => h.id === s.homework_id) })).filter((s) => s.hw);
  const todayStep = stepTasks.find((s) => s.day === run.day) ?? stepTasks.filter((s) => s.hw && !s.hw.done_at).at(-1);
  const doneDays = new Set(stepTasks.filter((s) => s.hw?.done_at).map((s) => s.day));
  const habitsDoneToday = habits.length > 0 && habits.every((h) => h.done_today);

  const toggleHabit = async (id: number) => {
    setBusy(true);
    try { await call('POST', `/habits/${id}/check`, { day: today }); await reload(); } catch { /* redraw as is */ }
    setBusy(false);
  };
  const finishStep = async (id: number, refl?: string) => {
    // One tap per step until the list has been read back. The endpoint is a toggle, and there is no
    // optimistic tick, so the row still looks undone while the server already has it done — a second
    // tap in that window puts it back and clears what was typed. The guard therefore covers the reload
    // too, and it is per step so tapping a different one is not silently dropped.
    if (sending.has(id)) return;
    setSending((x) => new Set(x).add(id));
    try {
      await call('POST', `/homework/${id}/toggle`, refl ? { reflection: refl } : undefined);
    } catch {
      /* the list below is re-read either way, so the truth comes back from the server */
    } finally {
      setReflecting(null); setReflection('');
      await reload();
      setSending((x) => { const next = new Set(x); next.delete(id); return next; });
    }
  };

  return (
    <D.Root open={open} onOpenChange={(o) => !o && onClose()}>
      <D.Portal>
        <D.Overlay className="fixed inset-0 z-40 bg-[var(--backdrop)] fade-in" />
        <D.Content className="fixed inset-0 z-50 flex flex-col overflow-y-auto bg-bg outline-none sm:inset-auto sm:left-1/2 sm:top-1/2 sm:max-h-[92dvh] sm:w-[min(560px,calc(100%-32px))] sm:-translate-x-1/2 sm:-translate-y-1/2 sm:rounded-card sm:[box-shadow:var(--shadow-lg)] sm:pop-in">
          <D.Title className="sr-only">{run.title}</D.Title>
          <D.Description className="sr-only">{run.summary}</D.Description>

          <div className="sticky top-0 z-10 border-b border-line bg-bg px-5 pb-6" style={{ paddingTop: 'calc(24px + env(safe-area-inset-top))' }}>
            <D.Close className="absolute right-4 top-4 pill bg-panel/70 p-2 text-text-2 hover:bg-panel" aria-label={t('common.close')} style={{ top: 'calc(16px + env(safe-area-inset-top))' }}><IconClose size={18} /></D.Close>
            <div className="font-display text-[22px] font-extrabold leading-tight">{run.title}</div>
            <div className="mt-4 flex items-end gap-3">
              <div>
                <div className="text-[13px] font-semibold text-text-2">{t('methods.day')}</div>
                <div className="font-display text-[44px] font-extrabold leading-none tabular-nums">{run.day}</div>
              </div>
              <div className="flex-1 pb-2">
                <div className="mb-1 flex justify-between text-[12px] text-text-3"><span>{t('methods.run.of', { days: run.days })}</span><span>{fmtDate(run.started_on, lang, 'd MMM')}</span></div>
                <Bar value={run.day} max={run.days} tone={run.status === 'done' ? 'success' : 'primary'} />
              </div>
            </div>
          </div>

          <div className="grid gap-3 px-4 py-4">
            {habits.length > 0 && (
              <Card className="pad">
                <div className="flex items-baseline justify-between gap-2">
                  <div className="font-display text-[15px] font-bold">{t('methods.rulesToday')}</div>
                  {habitsDoneToday && <span className="text-[13px] font-semibold text-success">{t('portal.allHabitsDone')}</span>}
                </div>
                <div className="mt-3 grid gap-2">
                  {habits.map((h) => (
                    <button key={h.id} type="button" disabled={busy} onClick={() => toggleHabit(h.id)} aria-pressed={h.done_today}
                      className="flex items-center gap-3 rounded-inner bg-panel-2 px-3 py-2.5 text-left transition-transform active:scale-[.99]">
                      {h.icon && <span className="text-lg leading-none">{h.icon}</span>}
                      <span className="min-w-0 flex-1">
                        <span className="block truncate text-[15px] font-medium">{h.title}</span>
                        {/* what is asked for this week, never a streak: a broken run is the
                            lapse-to-relapse mechanism the work is treating, and it has no business
                            being the number under somebody's rule (CLAUDE.md) */}
                        <span className="text-[12px] text-text-3">{t('habit.week')}: {h.week_done}/{h.week_target}</span>
                      </span>
                      <span className={clsx('flex h-9 w-9 flex-none items-center justify-center pill text-[16px] transition-colors', h.done_today ? 'bg-success text-success-ink' : 'bg-panel-3 text-text-3')}>{h.done_today ? '✓' : ''}</span>
                    </button>
                  ))}
                </div>
              </Card>
            )}

            {todayStep?.hw && (
              <Card className="pad">
                <div className="font-display text-[15px] font-bold">{t('methods.stepOfDay', { day: todayStep.day })}</div>
                <div className="mt-1.5 text-[15px] leading-relaxed">{todayStep.hw.text}</div>
                {todayStep.hw.done_at ? (
                  <div className="mt-3 flex items-center gap-2 text-[14px] font-semibold text-success"><IconCheck size={16} />{t('portal.done')}</div>
                ) : reflecting === todayStep.hw.id ? (
                  <div className="mt-3 grid gap-2 slide-up">
                    <Textarea rows={2} value={reflection} onChange={(e) => setReflection(e.target.value)} placeholder={t('portal.reflectionPlaceholder')} autoFocus />
                    <Button variant="primary" onClick={() => finishStep(todayStep.hw!.id, reflection)}>{t('common.done')}</Button>
                  </div>
                ) : (
                  <Button variant="accent" className="mt-3" onClick={() => setReflecting(todayStep.hw!.id)}><IconCheck size={16} />{t('portal.markDone')}</Button>
                )}
              </Card>
            )}

            <Card className="pad">
              <div className="font-display text-[15px] font-bold">{t('methods.allDays')}</div>
              <div className="mt-3 grid grid-cols-7 gap-1.5">
                {Array.from({ length: run.days }, (_, i) => i + 1).map((d) => {
                  const hasStep = stepTasks.some((s) => s.day === d);
                  const done = doneDays.has(d), future = d > run.day, isToday = d === run.day;
                  return (
                    <div key={d} title={`${t('methods.day')} ${d}`}
                      className={clsx('flex h-9 items-center justify-center rounded-field text-[13px] font-semibold tabular-nums',
                        done ? 'bg-success text-success-ink' : isToday ? 'bg-primary-soft text-primary ring-2 ring-primary' : future ? 'bg-panel-2 text-text-3' : hasStep ? 'bg-warning-soft text-warning' : 'bg-panel-3 text-text-3')}>
                      {d}
                    </div>
                  );
                })}
              </div>
            </Card>

            {run.summary && <p className="m-0 px-1 pb-2 text-[14px] leading-relaxed text-text-2">{run.summary}</p>}
          </div>
        </D.Content>
      </D.Portal>
    </D.Root>
  );
}
