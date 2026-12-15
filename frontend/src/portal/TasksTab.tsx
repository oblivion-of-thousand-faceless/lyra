// «Завдання»: the person's own list, on a calendar.
//
// Goals, habits and the marathon belong to the method app; this is not that. It is the thing a person
// opens in the morning to see what they set for themselves — a task on any day, next to what the
// therapist asked of them, in one list (Taras, 2026-09-22: «подивимось, що я там напланував на цей
// день/тиждень»). What was done stays, ticked, where it was: a list that only ever empties is a list
// of what is still owed.
import { useMemo, useState } from 'react';
import { clsx } from 'clsx';
import { useT } from '../lib/i18n';
import { fmtDate } from '../lib/format';
import { dayInZone } from '../lib/tz';
import { Card, Chip, EmptyState } from '../components/ui/Card';
import { Button } from '../components/ui/Button';
import { Dialog } from '../components/ui/Dialog';
import { DatePicker, Month } from '../components/ui/DatePicker';
import { Field, Input } from '../components/ui/Field';
import { IconCheck, IconClose, IconPlus, IconTasks } from '../components/icons/Icons';
import { ambientBurst } from './ambient/Ambient';
import { call, methodOwned, usePortal, type Portal } from './api';

type Task = Portal['homework'][number];
const DAY = 86400000;

function shift(day: string, by: number) {
  const d = new Date(`${day}T12:00:00`); d.setDate(d.getDate() + by);
  return `${d.getFullYear()}-${`${d.getMonth() + 1}`.padStart(2, '0')}-${`${d.getDate()}`.padStart(2, '0')}`;
}

export function TasksTab() {
  const { t, lang } = useT();
  const { data, reload, today } = usePortal();
  const owned = methodOwned(data);
  const tasks = useMemo(() => data.homework.filter((h) => !owned.homework.has(h.id)), [data.homework, owned.homework]);
  const [day, setDay] = useState<string>(today);
  const [adding, setAdding] = useState(false);
  const [editing, setEditing] = useState<Task | null>(null);
  const [busy, setBusy] = useState<Set<number>>(new Set());

  // the day a task belongs to: its due date, or — without one — the day it was ticked, or «без дати»
  const dayOf = (h: Task) => h.due_on ?? (h.done_at ? dayInZone(new Date(h.done_at)) : null);
  const byDay = useMemo(() => {
    const m = new Map<string, Task[]>();
    tasks.forEach((h) => { const k = dayOf(h) ?? ''; (m.get(k) ?? m.set(k, []).get(k)!).push(h); });
    return m;
  }, [tasks]);

  // the week around the chosen day, Monday first, and what lies on each
  const monday = shift(day, -((new Date(`${day}T12:00:00`).getDay() + 6) % 7));
  const week = Array.from({ length: 7 }, (_, i) => shift(monday, i));
  const on = byDay.get(day) ?? [];
  const undated = byDay.get('') ?? [];
  const overdue = tasks.filter((h) => !h.done_at && h.due_on && h.due_on < today && h.due_on !== day);

  const toggle = async (h: Task) => {
    if (busy.has(h.id)) return;
    setBusy((s) => new Set(s).add(h.id));
    try {
      await call('POST', `/homework/${h.id}/toggle`);
      if (!h.done_at) ambientBurst(document.getElementById(`task-${h.id}`));
      await reload();
    } catch { /* the list is re-read either way */ } finally {
      setBusy((s) => { const n = new Set(s); n.delete(h.id); return n; });
    }
  };
  const remove = async (h: Task) => {
    try { await call('DELETE', `/homework/${h.id}`); await reload(); } catch { /* stays */ }
  };

  const Row = ({ h }: { h: Task }) => {
    const mine = h.created_by === 'client';
    return (
      <div id={`task-${h.id}`} className="pad-row flex items-start gap-3">
        <button type="button" aria-pressed={!!h.done_at} onClick={() => toggle(h)} aria-label={h.text}
          className={clsx('mt-0.5 flex h-7 w-7 flex-none items-center justify-center rounded-mark border-2 transition-colors',
            h.done_at ? 'border-success bg-success text-success-ink' : 'border-line-strong hover:border-primary')}>
          {h.done_at && <IconCheck size={15} />}
        </button>
        <div className="min-w-0 flex-1">
          <div className={clsx('text-[15.5px] leading-snug', h.done_at && 'text-text-3 line-through')}>{h.text}</div>
          <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[12.5px] text-text-3">
            {!mine && <Chip tone="neutral">{t('portal.tasks.fromTherapist')}</Chip>}
            {h.due_on && h.due_on !== day && <span>{t('hw.due')} {fmtDate(h.due_on, lang, 'd MMM')}</span>}
            {h.reflection && <span className="truncate">«{h.reflection}»</span>}
          </div>
        </div>
        {mine && !h.done_at && (
          <button type="button" onClick={() => setEditing(h)} aria-label={t('common.edit')}
            className="flex h-8 w-8 flex-none items-center justify-center pill text-text-3 transition-colors hover:bg-panel-2 hover:text-text">
            <IconPlus size={15} className="rotate-45" />
          </button>
        )}
      </div>
    );
  };

  return (
    <div className="grid gap-6">
      <h1 className="sr-only">{t('portal.tab.tasks')}</h1>
      <div className="bento">
        <div className="bento-col md:col-span-6 xl:col-span-7">
          <header data-ambient-clear className="grid gap-3 px-1 pt-1 sm:pt-3">
            <div className="label text-[13px] font-semibold text-text-2">{fmtDate(day, lang, 'LLLL yyyy')}</div>
            <h2 className="t-display m-0">{day === today ? t('common.today') : day === shift(today, 1) ? t('common.tomorrow') : fmtDate(day, lang, 'EEEE, d MMMM')}</h2>
            <div className="text-[17px] text-text-2">
              {on.length ? t('portal.tasks.count', { count: on.length, done: on.filter((h) => h.done_at).length }) : t('portal.tasks.free')}
            </div>
          </header>

          {/* the week, as seven days that can be pressed: a mark under each says something lies on it */}
          <div className="surface flex overflow-hidden">
            {week.map((d) => {
              const list = byDay.get(d) ?? [], open = list.filter((h) => !h.done_at).length;
              return (
                <button key={d} type="button" aria-pressed={d === day} onClick={() => setDay(d)}
                  className={clsx('grid flex-1 justify-items-center gap-1 py-3 transition-colors', d === day ? 'bg-primary-soft' : 'hover:bg-panel-2')}>
                  <span className={clsx('text-[11px] font-semibold uppercase', d === today ? 'text-primary' : 'text-text-3')}>{fmtDate(d, lang, 'EEE')}</span>
                  <span className={clsx('font-display text-[20px] font-extrabold tabular-nums', d === day ? 'text-primary' : '')}>{Number(d.slice(8))}</span>
                  <span className="flex h-2 gap-0.5">
                    {list.slice(0, 4).map((h) => <span key={h.id} className={clsx('h-1.5 w-1.5 pill', h.done_at ? 'bg-success' : 'bg-primary')} />)}
                  </span>
                  <span className="sr-only">{open ? t('portal.tasks.open', { count: open }) : ''}</span>
                </button>
              );
            })}
          </div>

          <Card className="overflow-hidden">
            <div className="pad-head pad-x flex items-center justify-between gap-3">
              <h3 className="t-title m-0">{t('portal.tasks.onDay')}</h3>
              <Button variant="primary" size="sm" onClick={() => setAdding(true)}><IconPlus size={15} />{t('portal.tasks.add')}</Button>
            </div>
            {on.length ? <div className="divide-y divide-line">{on.map((h) => <Row key={h.id} h={h} />)}</div>
              : <EmptyState icon={<IconTasks size={30} />} title={t('portal.tasks.none')} className="py-8" />}
          </Card>

          {overdue.length > 0 && (
            <Card className="overflow-hidden">
              <div className="pad-head pad-x"><h3 className="t-title m-0 text-warning">{t('portal.tasks.overdue')}</h3></div>
              <div className="divide-y divide-line">{overdue.map((h) => <Row key={h.id} h={h} />)}</div>
            </Card>
          )}
          {undated.length > 0 && (
            <Card className="overflow-hidden">
              <div className="pad-head pad-x"><h3 className="t-title m-0">{t('portal.tasks.undated')}</h3></div>
              <div className="divide-y divide-line">{undated.map((h) => <Row key={h.id} h={h} />)}</div>
            </Card>
          )}
        </div>

        <div className="bento-col md:col-span-6 xl:col-span-5">
          {/* the month, with the same marks: the picture of a planned month is what brings a person back */}
          <Card className="pad">
            <Month value={day} onPick={setDay} presets="none"
              marks={(d) => { const l = byDay.get(d); return l ? { open: l.filter((h) => !h.done_at).length, done: l.filter((h) => !!h.done_at).length } : undefined; }} />
          </Card>
          <Done tasks={tasks} today={today} />
        </div>
      </div>

      <Dialog open={adding || !!editing} onOpenChange={(o) => { if (!o) { setAdding(false); setEditing(null); } }}
        title={editing ? t('common.edit') : t('portal.tasks.add')}>
        {(adding || editing) && (
          <TaskForm initial={editing ?? { text: '', due_on: day }} onDelete={editing ? () => { const h = editing; setEditing(null); void remove(h); } : undefined}
            onDone={async (text, due) => {
              try {
                if (editing) await call('PATCH', `/homework/${editing.id}`, { text, due_on: due });
                else await call('POST', '/homework', { text, due_on: due });
                setAdding(false); setEditing(null); if (due) setDay(due); await reload();
              } catch { /* the form stays */ }
            }} />
        )}
      </Dialog>
    </div>
  );
}

function TaskForm({ initial, onDone, onDelete }: {
  initial: { text: string; due_on: string | null }; onDone: (text: string, due: string | null) => Promise<void>; onDelete?: () => void;
}) {
  const { t } = useT();
  const [text, setText] = useState(initial.text);
  const [due, setDue] = useState(initial.due_on ?? '');
  const [busy, setBusy] = useState(false);
  return (
    <form className="grid gap-3" onSubmit={async (e) => { e.preventDefault(); if (!text.trim()) return; setBusy(true); await onDone(text.trim(), due || null); setBusy(false); }}>
      <Field label={t('portal.tasks.what')}><Input value={text} onChange={(e) => setText(e.target.value)} maxLength={400} autoFocus /></Field>
      <DatePicker value={due} onChange={setDue} label={t('portal.tasks.when')} presets="due" />
      <div className="flex items-center gap-2">
        <Button type="submit" variant="primary" loading={busy} disabled={!text.trim()}>{t('common.save')}</Button>
        {onDelete && <Button variant="ghost" onClick={onDelete}><IconClose size={14} />{t('common.delete')}</Button>}
      </div>
    </form>
  );
}

/** What was done lately, day by day — the half of the list that says the list is working. */
function Done({ tasks, today }: { tasks: Task[]; today: string }) {
  const { t, lang } = useT();
  const done = tasks.filter((h) => h.done_at && Date.parse(`${dayInZone(new Date(h.done_at))}T12:00:00Z`) >= Date.parse(`${today}T12:00:00Z`) - 30 * DAY)
    .sort((a, b) => Date.parse(b.done_at!) - Date.parse(a.done_at!));
  if (!done.length) return null;
  const groups: { day: string; items: Task[] }[] = [];
  done.forEach((h) => { const d = dayInZone(new Date(h.done_at!)); const g = groups[groups.length - 1]; if (g && g.day === d) g.items.push(h); else groups.push({ day: d, items: [h] }); });
  return (
    <Card className="pad">
      <h3 className="t-title m-0">{t('portal.tasks.done')}</h3>
      <div className="mt-3 grid gap-3">
        {groups.slice(0, 8).map((g) => (
          <div key={g.day} className="grid grid-cols-[64px_minmax(0,1fr)] gap-3">
            <span className="text-[13px] font-semibold text-text-2">{g.day === today ? t('common.today') : fmtDate(g.day, lang, 'd MMM')}</span>
            <ul className="m-0 grid list-none gap-1 p-0">
              {g.items.map((h) => <li key={h.id} className="flex items-start gap-2 text-[14.5px] text-text-2"><IconCheck size={14} className="mt-1 flex-none text-success" /><span className="min-w-0">{h.text}</span></li>)}
            </ul>
          </div>
        ))}
      </div>
    </Card>
  );
}
