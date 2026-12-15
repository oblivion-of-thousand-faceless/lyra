// Editor for a therapist's own method: a page rather than a dialog — a method can run to twenty-one
// steps, and you need to see them as a list. The form speaks the language of the method: name,
// description, daily rules, steps by day. No plumbing fields (research 6).
import { useEffect, useMemo, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { clsx } from 'clsx';
import { ArrowLeft, Check, Plus, Trash2 } from 'lucide-react';
import { api, ApiError } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import type { MethodHabit, MethodOut, MethodStep } from '@/lib/types';
import { Button } from '@/components/ui/Button';
import { Card, Chip, Skeleton } from '@/components/ui/Card';
import { GrowingTextarea } from '@/components/ui/Field';
import { Segmented } from '@/components/ui/Misc';
import { Dialog } from '@/components/ui/Dialog';

type Draft = { title: string; summary: string; kind: MethodOut['kind']; days: number; habits: MethodHabit[]; steps: MethodStep[] };
const EMPTY: Draft = { title: '', summary: '', kind: 'marathon', days: 21, habits: [], steps: [] };
const KINDS = ['marathon', 'exercise', 'protocol'] as const;
const line = 'w-full rounded-field bg-panel-2 px-3 py-2 text-[15px] outline-none placeholder:text-text-3 focus:ring-4 focus:ring-primary-soft';

export function MethodEditorPage() {
  const { id: idParam } = useParams();
  const id = idParam ? Number(idParam) : 0;
  const { t } = useT();
  const nav = useNavigate();
  const qc = useQueryClient();
  const { data: loaded, isLoading } = useQuery({ queryKey: keys.method(id), queryFn: () => api.method(id), enabled: !!id });
  const [v, setV] = useState<Draft>(EMPTY);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [touched, setTouched] = useState(false);

  useEffect(() => {
    if (!loaded) return;
    setV({ title: loaded.title, summary: loaded.summary, kind: loaded.kind, days: loaded.days, habits: loaded.habits, steps: loaded.steps });
  }, [loaded]);

  const save = useMutation({
    // Blank rows never leave the editor. Only the title was checked, so a method saved with three
    // empty steps and an empty rule reached the client as a programme of checkboxes with no text on
    // them — and nothing on their side can edit it.
    mutationFn: () => {
      const body = { ...v, steps: v.steps.filter((x) => x.title.trim() || x.text.trim()), habits: v.habits.filter((x) => x.title.trim()) };
      return id ? api.patchMethod(id, body) : api.createMethod(body);
    },
    onSuccess: (m) => {
      qc.invalidateQueries({ queryKey: keys.methods });
      qc.setQueryData(keys.method(m.id), m);
      toast.success(t('common.saved'));
      nav(`/methods?open=${m.id}`);
    },
    onError: (e) => toast.error((e as ApiError).status === 422 ? t('methods.editor.invalid') : (e as Error).message),
  });
  const remove = useMutation({
    mutationFn: () => api.deleteMethod(id),
    onSuccess: () => { qc.invalidateQueries({ queryKey: keys.methods }); nav('/methods'); },
    onError: (e) => toast.error((e as ApiError).status === 409 ? t('methods.editor.inUse') : (e as Error).message),
  });

  const set = (patch: Partial<Draft>) => { setTouched(true); setV((x) => ({ ...x, ...patch })); };
  const setStep = (i: number, patch: Partial<MethodStep>) => set({ steps: v.steps.map((s, k) => (k === i ? { ...s, ...patch } : s)) });
  const setHabit = (i: number, patch: Partial<MethodHabit>) => set({ habits: v.habits.map((h, k) => (k === i ? { ...h, ...patch } : h)) });
  const addStep = () => {
    const next = Math.min(v.days, (v.steps.length ? Math.max(...v.steps.map((s) => s.day)) : 0) + 1);
    set({ steps: [...v.steps, { day: next, kind: 'homework', title: '', text: '' }] });
  };
  const sorted = useMemo(() => v.steps.map((s, i) => ({ s, i })).sort((a, b) => a.s.day - b.s.day), [v.steps]);
  const ready = v.title.trim().length > 0;

  if (id && isLoading) return <div className="grid gap-3"><Skeleton className="h-32 rounded-card" /><Skeleton className="h-64 rounded-card" /></div>;
  if (id && loaded && !loaded.mine) { nav('/methods'); return null; }

  return (
    <div className="mx-auto grid max-w-[880px] gap-5">
      <div className="flex items-center gap-2">
        <button type="button" onClick={() => nav('/methods')} className="inline-flex items-center gap-1.5 rounded-full px-3 py-1.5 text-sm font-semibold text-text-2 hover:bg-panel-3"><ArrowLeft size={16} />{t('nav.methods')}</button>
        <div className="ml-auto flex items-center gap-2">
          {id > 0 && <Button variant="ghost" onClick={() => setConfirmDelete(true)}><Trash2 size={15} />{t('common.delete')}</Button>}
          <Button variant="primary" className="shadow-[var(--shadow-cta)]" disabled={!ready || (!touched && !!id)} loading={save.isPending} onClick={() => save.mutate()}><Check size={16} />{t('common.save')}</Button>
        </div>
      </div>

      <section className="surface px-6 py-6 md:px-8" style={{ background: 'var(--hero-grad)' }}>
        <input value={v.title} onChange={(e) => set({ title: e.target.value })} placeholder={t('methods.editor.titlePlaceholder')} aria-label={t('methods.editor.title')}
          className="w-full bg-transparent font-display text-[26px] font-extrabold leading-tight tracking-tight outline-none placeholder:text-text-3" />
        <GrowingTextarea minRows={1} value={v.summary} onChange={(e) => set({ summary: e.target.value })} placeholder={t('methods.editor.summaryPlaceholder')} aria-label={t('methods.editor.summary')} className="mt-1 text-[15px] text-text-2" />
        <div className="mt-4 flex flex-wrap items-center gap-3">
          <Segmented label={t('methods.kind')} value={v.kind} onChange={(k) => set({ kind: k })} options={KINDS.map((k) => ({ value: k, label: t(`methods.kind.${k}`) }))} />
          <label className="inline-flex h-9 items-center gap-1.5 pill bg-panel px-3.5 text-[13px] font-semibold [box-shadow:var(--elev)] focus-within:ring-4 focus-within:ring-primary-soft">
            <span className="text-text-3">{t('methods.editor.days')}:</span>
            <input type="number" min={1} max={365} value={v.days} onChange={(e) => set({ days: Math.max(1, Math.min(365, Number(e.target.value) || 1)) })}
              className="w-12 bg-transparent font-semibold tabular-nums outline-none" aria-label={t('methods.editor.days')} />
          </label>
        </div>
      </section>

      <Card className="px-6 py-5 md:px-8">
        <div className="flex flex-wrap items-baseline gap-2">
          <h2 className="m-0 font-display text-[17px] font-bold">{t('methods.editor.habits')}</h2>
        </div>
        <div className="mt-3 grid gap-2">
          {v.habits.map((h, i) => (
            // on a phone four tracks left the rule's own field at 86px — «Наприкл» — while the
            // emoji box beside it had 56: below `sm` the row is two lines instead
            <div key={i} className="grid grid-cols-[56px_1fr] items-center gap-2 sm:grid-cols-[56px_1fr_auto_auto]">
              <input value={h.icon} onChange={(e) => setHabit(i, { icon: e.target.value.slice(0, 4) })} placeholder="🌙" aria-label={t('habit.icon')} className={clsx(line, 'text-center')} />
              <input value={h.title} onChange={(e) => setHabit(i, { title: e.target.value })} placeholder={t('methods.editor.habitPlaceholder')} aria-label={t('methods.editor.habits')} className={line} />
              <label className="col-start-2 inline-flex items-center gap-1.5 justify-self-start rounded-field bg-panel-2 px-3 py-2 text-[13px] sm:col-start-auto">
                <span className="text-text-3">{t('habit.perWeek')}:</span>
                <select value={h.days_per_week} onChange={(e) => setHabit(i, { days_per_week: Number(e.target.value) })} className="bg-transparent font-semibold outline-none" aria-label={t('habit.daysPerWeek')}>
                  {[1, 2, 3, 4, 5, 6, 7].map((d) => <option key={d} value={d}>{d}</option>)}
                </select>
              </label>
              <Button size="sm" variant="ghost" className="justify-self-end" aria-label={t('common.delete')} onClick={() => set({ habits: v.habits.filter((_, k) => k !== i) })}><Trash2 size={15} /></Button>
            </div>
          ))}
          <Button size="sm" variant="secondary" className="justify-self-start" onClick={() => set({ habits: [...v.habits, { title: '', icon: '', days_per_week: 7 }] })}><Plus size={14} />{t('methods.editor.addHabit')}</Button>
        </div>
      </Card>

      <Card className="px-6 py-5 md:px-8">
        <div className="flex flex-wrap items-baseline gap-2">
          <h2 className="m-0 font-display text-[17px] font-bold">{t('methods.steps')}</h2>
        </div>
        <div className="mt-3 grid gap-3">
          {sorted.map(({ s, i }) => (
            <div key={i} className="grid grid-cols-[64px_1fr_auto] items-start gap-3">
              <label className="rounded-inner bg-panel-2 px-2 py-2 text-center">
                <span className="block text-[10px] font-semibold uppercase text-text-3">{t('methods.day')}</span>
                <input type="number" min={1} max={v.days} value={s.day} onChange={(e) => setStep(i, { day: Math.max(1, Math.min(v.days, Number(e.target.value) || 1)) })}
                  className="w-full bg-transparent text-center font-display text-[17px] font-extrabold tabular-nums outline-none" aria-label={t('methods.day')} />
              </label>
              <div className="grid gap-1.5">
                <input value={s.title} onChange={(e) => setStep(i, { title: e.target.value })} placeholder={t('methods.editor.stepTitlePlaceholder')} aria-label={t('methods.editor.stepTitle')} className={clsx(line, 'font-semibold')} />
                <GrowingTextarea minRows={1} value={s.text} onChange={(e) => setStep(i, { text: e.target.value })} placeholder={t('methods.editor.stepTextPlaceholder')} aria-label={t('methods.editor.stepText')} className="rounded-field bg-panel-2 px-3 py-2" />
              </div>
              <Button size="sm" variant="ghost" aria-label={t('common.delete')} onClick={() => set({ steps: v.steps.filter((_, k) => k !== i) })}><Trash2 size={15} /></Button>
            </div>
          ))}
          {!v.steps.length && <div className="rounded-inner bg-panel-2 px-4 py-6 text-center text-[14px] text-text-3">{t('methods.editor.noSteps')}</div>}
          <Button size="sm" variant="secondary" className="justify-self-start" onClick={addStep}><Plus size={14} />{t('methods.editor.addStep')}</Button>
        </div>
      </Card>

      <div className="flex flex-wrap items-center gap-2 px-1 text-[13px] text-text-3">
        <Chip>{t('methods.editor.stepsCount', { count: v.steps.length })}</Chip>
        <Chip>{t('methods.editor.habitsCount', { count: v.habits.length })}</Chip>
      </div>

      {/* the warning belongs before the decision, not after it: the server refuses to delete a method a
          client is running, and that refusal used to arrive as a red message once «Видалити» was pressed */}
      <Dialog open={confirmDelete} onOpenChange={setConfirmDelete} title={t('methods.editor.deleteTitle')}
        description={loaded && loaded.runs > 0 ? t('methods.editor.deleteAssigned', { count: loaded.runs }) : undefined}>
        <div className="flex justify-end gap-2"><Button onClick={() => setConfirmDelete(false)}>{t('common.cancel')}</Button><Button variant="danger" disabled={!!loaded && loaded.runs > 0} onClick={() => remove.mutate()} loading={remove.isPending}>{t('common.delete')}</Button></div>
      </Dialog>
    </div>
  );
}
