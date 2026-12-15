// The therapist's own list, on the home screen: what to do today, this week, and later.
//
// A note is a thought about somebody; this is a thing to do — «оновити договір до п'ятниці»,
// «замовити бланки». They were being written as notes and lost among them (Taras, 2026-09-22). One
// line, one day, done or not; the day is a date picker because the week is how a practice thinks.
import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { clsx } from 'clsx';
import { Check, Plus, Trash2 } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtDate, fmtRelativeDay, todayISO } from '@/lib/format';
import type { TherapistTask } from '@/lib/types';
import { Card, CardHeader } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Field';
import { DatePicker } from '@/components/ui/DatePicker';

export function Todo() {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const { data: tasks = [] } = useQuery({ queryKey: keys.tasks, queryFn: api.tasks });
  const done = () => qc.invalidateQueries({ queryKey: keys.tasks });
  const [text, setText] = useState('');
  const [due, setDue] = useState(todayISO());
  const add = useMutation({ mutationFn: () => api.addTask({ text: text.trim(), due_on: due || null }), onSuccess: () => { setText(''); done(); } });
  const toggle = useMutation({ mutationFn: api.toggleTask, onSuccess: done });
  const remove = useMutation({ mutationFn: api.deleteTask, onSuccess: done });
  const move = useMutation({ mutationFn: ({ id, d }: { id: number; d: string }) => api.editTask(id, { due_on: d || null }), onSuccess: done });

  const today = todayISO();
  const week = (() => { const d = new Date(`${today}T12:00:00`); d.setDate(d.getDate() + 7); return d.toISOString().slice(0, 10); })();
  const open = tasks.filter((x) => !x.done_at);
  const groups: { key: string; label: string; rows: TherapistTask[] }[] = [
    { key: 'over', label: t('todo.overdue'), rows: open.filter((x) => x.due_on && x.due_on < today) },
    { key: 'today', label: t('common.today'), rows: open.filter((x) => x.due_on === today) },
    { key: 'week', label: t('todo.week'), rows: open.filter((x) => x.due_on && x.due_on > today && x.due_on <= week) },
    { key: 'later', label: t('todo.later'), rows: open.filter((x) => !x.due_on || x.due_on > week) },
  ].filter((g) => g.rows.length);
  const finished = tasks.filter((x) => x.done_at).sort((a, b) => Date.parse(b.done_at!) - Date.parse(a.done_at!)).slice(0, 5);

  const Row = ({ x }: { x: TherapistTask }) => (
    <div className="flex items-center gap-3 px-5 py-2.5">
      <button type="button" aria-pressed={!!x.done_at} aria-label={x.text} onClick={() => toggle.mutate(x.id)}
        className={clsx('flex h-6 w-6 flex-none items-center justify-center rounded-mark border-2 transition-colors',
          x.done_at ? 'border-success bg-success text-success-ink' : 'border-line-strong hover:border-primary')}>
        {x.done_at && <Check size={13} />}
      </button>
      <span className={clsx('min-w-0 flex-1 text-[14.5px]', x.done_at && 'text-text-3 line-through')}>{x.text}</span>
      {!x.done_at && <DatePicker variant="compact" value={x.due_on ?? ''} onChange={(d) => move.mutate({ id: x.id, d })} label={t('todo.when')} presets="due" pattern="d MMM" />}
      {x.done_at && <span className="text-[12px] text-text-3">{fmtRelativeDay(x.done_at, lang, t)}</span>}
      <Button variant="ghost" size="icon" onClick={() => remove.mutate(x.id)} title={t('common.delete')}><Trash2 size={15} /></Button>
    </div>
  );

  return (
    <Card>
      <CardHeader title={t('todo.title')} sub={open.length ? String(open.length) : undefined} />
      <form className="flex flex-wrap items-center gap-2 px-5 pb-3" onSubmit={(e) => { e.preventDefault(); if (text.trim()) add.mutate(); }}>
        <Input value={text} onChange={(e) => setText(e.target.value)} placeholder={t('todo.placeholder')} maxLength={400} className="min-w-0 flex-1 basis-56" />
        <DatePicker variant="compact" value={due} onChange={setDue} label={t('todo.when')} presets="due" pattern="d MMM" />
        <Button type="submit" variant="primary" size="sm" loading={add.isPending} disabled={!text.trim()}><Plus size={14} />{t('common.add')}</Button>
      </form>
      {groups.length === 0 && finished.length === 0 && <div className="px-5 pb-5 text-[14px] text-text-3">{t('todo.none')}</div>}
      {groups.map((g) => (
        <div key={g.key}>
          <div className={clsx('label px-5 py-1.5 text-[11.5px] font-semibold', g.key === 'over' ? 'bg-warning-soft text-warning' : 'bg-panel-2 text-text-2')}>
            {g.label}{g.key === 'week' ? ` · ${t('todo.until', { date: fmtDate(week, lang, 'd MMM') })}` : ''}
          </div>
          <div className="divide-y divide-line">{g.rows.map((x) => <Row key={x.id} x={x} />)}</div>
        </div>
      ))}
      {finished.length > 0 && (
        <div>
          <div className="label bg-panel-2 px-5 py-1.5 text-[11.5px] font-semibold text-text-2">{t('todo.done')}</div>
          <div className="divide-y divide-line">{finished.map((x) => <Row key={x.id} x={x} />)}</div>
        </div>
      )}
    </Card>
  );
}
