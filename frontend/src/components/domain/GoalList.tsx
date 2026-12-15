// Treatment goals with 0–10 progress — the "golden thread" between sessions.
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { Check, Eye, EyeOff, MoreHorizontal, Target, User } from 'lucide-react';
import { api } from '@/lib/api';
import { useT } from '@/lib/i18n';
import { fmtDate, todayISO } from '@/lib/format';
import type { Goal } from '@/lib/types';
import { Chip, EmptyState } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { Bar, Sparkline } from '@/components/ui/Charts';
import { Dropdown, Switch } from '@/components/ui/Misc';
import { Dialog } from '@/components/ui/Dialog';
import { Field, Input, Textarea } from '@/components/ui/Field';
import { DateField } from '@/components/ui/DatePicker';

export function GoalList({ goals, clientId, sessionId }: { goals: Goal[]; clientId: number; sessionId?: number }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const [rating, setRating] = useState<Goal | null>(null);
  const invalidate = () => qc.invalidateQueries({ queryKey: ['goals', clientId] });
  const patch = useMutation({ mutationFn: ({ id, p }: { id: number; p: Record<string, unknown> }) => api.patchGoal(id, p), onSuccess: invalidate });
  const remove = useMutation({ mutationFn: (id: number) => api.deleteGoal(id), onSuccess: invalidate });
  const rate = useMutation({ mutationFn: ({ id, score, note }: { id: number; score: number; note: string }) => api.goalUpdate(id, { score, note, session_id: sessionId ?? null }), onSuccess: () => { invalidate(); setRating(null); }, onError: (e) => toast.error((e as Error).message) });

  if (!goals.length) return <EmptyState icon={<Target />} title={t('goal.none')} />;
  return (
    <div className="divide-y divide-line">
      {goals.map((g) => (
        <div key={g.id} className="px-4 py-3">
          <div className="flex items-start gap-3">
            <div className="min-w-0 flex-1">
              <div className="flex flex-wrap items-center gap-2">
                <span className={g.status !== 'active' ? 'text-text-3 line-through' : 'font-semibold'}>{g.title}</span>
                {g.status !== 'active' && <Chip tone={g.status === 'achieved' ? 'ok' : 'neutral'}>{t(`goal.status.${g.status}`)}</Chip>}
                {g.target_on && g.status === 'active' && <Chip>{t('goal.target')} {fmtDate(g.target_on, lang)}</Chip>}
                {g.created_by === 'client' ? <Chip tone="violet"><User size={11} />{t('goal.byClient')}</Chip> : g.visible_to_client && <Chip tone="active"><Eye size={11} />{t('goal.visible')}</Chip>}
              </div>
              {g.description && <div className="mt-1 text-sm text-text-2 whitespace-pre-wrap">{g.description}</div>}
              <div className="mt-2 flex items-center gap-3">
                <Bar value={g.last_score ?? 0} max={10} tone={g.status === 'achieved' ? 'success' : 'primary'} className="max-w-[220px] shrink" />
                <span className="shrink-0 whitespace-nowrap text-xs text-text-3">{g.last_score ?? '—'} / 10</span>
                {g.updates.length > 1 && <div className="w-24 shrink-0"><Sparkline points={g.updates.map((u, i) => ({ x: i, y: u.score, label: `${fmtDate(u.at, lang)}: ${u.score}${u.by === 'client' ? ` · ${t('goal.byClientRating')}` : ''}` }))} max={10} height={28} /></div>}
                {g.updates.some((u) => u.by === 'client') && <span className="shrink-0 text-xs text-violet">{t('goal.byClientRating')}: {[...g.updates].reverse().find((u) => u.by === 'client')!.score}</span>}
              </div>
            </div>
            {g.status === 'active' && <Button size="sm" variant="accent" onClick={() => setRating(g)}>{t('goal.rate')}</Button>}
            <Dropdown trigger={<Button variant="ghost" size="icon" aria-label={t('common.more')}><MoreHorizontal size={16} /></Button>} items={[
              ...(g.created_by === 'therapist' ? [{ label: t('goal.visible'), icon: g.visible_to_client ? <EyeOff size={14} /> : <Eye size={14} />, onSelect: () => patch.mutate({ id: g.id, p: { visible_to_client: !g.visible_to_client } }) }] : []),
              ...(g.status === 'active'
                ? [{ label: t('goal.achieve'), icon: <Check size={14} />, onSelect: () => patch.mutate({ id: g.id, p: { status: 'achieved' } }) }, { label: t('goal.drop'), onSelect: () => patch.mutate({ id: g.id, p: { status: 'dropped' } }) }]
                : [{ label: t('goal.reopen'), onSelect: () => patch.mutate({ id: g.id, p: { status: 'active' } }) }]),
              { label: t('common.delete'), danger: true, onSelect: () => remove.mutate(g.id) },
            ]} />
          </div>
        </div>
      ))}
      <Dialog open={!!rating} onOpenChange={(o) => !o && setRating(null)} title={rating?.title ?? ''} description={t('session.goalScoreHint')}>
        {rating && <RateForm initial={rating.last_score ?? 5} onSubmit={(score, note) => rate.mutate({ id: rating.id, score, note })} busy={rate.isPending} />}
      </Dialog>
    </div>
  );
}

function RateForm({ initial, onSubmit, busy }: { initial: number; onSubmit: (s: number, n: string) => void; busy: boolean }) {
  const { t } = useT();
  const [score, setScore] = useState(initial);
  const [note, setNote] = useState('');
  return (
    <div className="grid gap-4">
      <div className="grid grid-cols-11 gap-1">
        {Array.from({ length: 11 }, (_, i) => (
          <button key={i} type="button" onClick={() => setScore(i)} className={`h-10 rounded-lg text-sm font-semibold ${score === i ? 'bg-primary text-on-primary' : 'bg-panel-3 text-text-2 hover:bg-line'}`}>{i}</button>
        ))}
      </div>
      <Field label={t('client.note')}><Textarea rows={2} value={note} onChange={(e) => setNote(e.target.value)} /></Field>
      <Button variant="primary" loading={busy} onClick={() => onSubmit(score, note)}>{t('common.save')}</Button>
    </div>
  );
}

export function NewGoalForm({ clientId, onDone }: { clientId: number; onDone: () => void }) {
  const { t } = useT();
  const qc = useQueryClient();
  const [title, setTitle] = useState('');
  const [target, setTarget] = useState('');
  const [visible, setVisible] = useState(true);
  const create = useMutation({ mutationFn: () => api.createGoal(clientId, { title, target_on: target || null, visible_to_client: visible }), onSuccess: () => { qc.invalidateQueries({ queryKey: ['goals', clientId] }); setTitle(''); setTarget(''); onDone(); } });
  return (
    <form className="grid gap-3" onSubmit={(e) => { e.preventDefault(); if (title.trim()) create.mutate(); }}>
      <Field label={t('goal.new')}><Input value={title} onChange={(e) => setTitle(e.target.value)} placeholder={t('goal.placeholder')} autoFocus /></Field>
      <DateField label={t('goal.target')} value={target} onChange={setTarget} min={todayISO()} />
      <Switch checked={visible} onCheckedChange={setVisible} label={t('goal.visible')} />
      <Button type="submit" variant="primary" loading={create.isPending} disabled={!title.trim()}>{t('common.create')}</Button>
    </form>
  );
}
