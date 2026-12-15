import { useMutation, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { Trash2 } from 'lucide-react';
import { clsx } from 'clsx';
import { api } from '@/lib/api';
import { useT } from '@/lib/i18n';
import { fmtDate, todayISO } from '@/lib/format';
import type { Homework } from '@/lib/types';
import { Chip, EmptyState } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { DatePicker } from '@/components/ui/DatePicker';

export function HomeworkList({ items, clientId }: { items: Homework[]; clientId: number }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const invalidate = () => { qc.invalidateQueries({ queryKey: ['homework', clientId] }); qc.invalidateQueries({ queryKey: ['today'] }); qc.invalidateQueries({ queryKey: ['client', String(clientId)] }); };
  const toggle = useMutation({ mutationFn: (id: number) => api.toggleHomework(id), onSuccess: invalidate, onError: (e) => toast.error((e as Error).message) });
  const due = useMutation({ mutationFn: ({ id, d }: { id: number; d: string }) => api.patchHomework(id, { due_on: d || null }), onSuccess: invalidate });
  const remove = useMutation({ mutationFn: (id: number) => api.deleteHomework(id), onSuccess: invalidate });
  if (!items.length) return <EmptyState title={t('hw.none')} />;
  const today = todayISO();
  return (
    <div className="divide-y divide-line">
      {/* a native date input will not shrink, so in the session's narrow right column it took the width
          and the task's own words collapsed to about 150px; the controls wrap onto their own line */}
      {items.map((h) => {
        const overdue = !h.done_at && h.due_on && h.due_on < today;
        return (
          <div key={h.id} className="flex flex-wrap items-start gap-x-3 gap-y-2 px-4 py-3">
            <input type="checkbox" checked={!!h.done_at} onChange={() => toggle.mutate(h.id)} aria-label={t('hw.toggle')} className="mt-1 h-5 w-5 flex-none accent-[var(--success)]" />
            <div className="min-w-0 flex-1 basis-48">
              <div className={clsx('break-words', h.done_at && 'text-text-3 line-through')}>{h.text}</div>
              <div className="mt-1 flex flex-wrap items-center gap-2 text-xs">
                {/* the client's own tasks are theirs: the therapist reads them, as they read the journal */}
                {h.created_by === 'client' && <Chip tone="violet">{t('hw.ownTask')}</Chip>}
                {h.due_on && <Chip tone={overdue ? 'danger' : 'neutral'}>{t('hw.due')} {fmtDate(h.due_on, lang)}</Chip>}
                {h.done_at && <Chip tone="ok">{t(`hw.doneBy_${h.done_by || 'therapist'}`)} · {fmtDate(h.done_at, lang)}</Chip>}
              </div>
              {h.reflection && <div className="mt-2 rounded-xl bg-panel-2 px-3 py-2 text-sm"><span className="text-xs font-semibold text-text-3">{t('hw.reflection')}</span><div className="whitespace-pre-wrap">{h.reflection}</div></div>}
            </div>
            <div className="ml-auto flex flex-none items-center gap-2">
              <DatePicker variant="compact" className="hidden sm:flex" value={h.due_on ?? ''} onChange={(d) => due.mutate({ id: h.id, d })} label={t('hw.due')} presets="due" pattern="d MMM" />
              <Button variant="ghost" size="icon" onClick={() => remove.mutate(h.id)} title={t('common.delete')}><Trash2 size={16} /></Button>
            </div>
          </div>
        );
      })}
    </div>
  );
}
