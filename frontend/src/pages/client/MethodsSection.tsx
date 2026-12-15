// The client's methods: what is running, which day it is on, how many steps are done. You assign them from the catalogue.
import { Link } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Pause, Play, Square, Trash2 } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtDate } from '@/lib/format';
import { Button } from '@/components/ui/Button';
import { Card, CardHeader, Chip, EmptyState } from '@/components/ui/Card';
import { Bar } from '@/components/ui/Charts';

export function MethodsSection({ clientId }: { clientId: number }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const { data: runs = [] } = useQuery({ queryKey: keys.clientMethods(clientId), queryFn: () => api.clientMethods(clientId) });
  const invalidate = () => { qc.invalidateQueries({ queryKey: keys.clientMethods(clientId) }); qc.invalidateQueries({ queryKey: ['homework', clientId] }); qc.invalidateQueries({ queryKey: ['habits', clientId] }); };
  const patch = useMutation({ mutationFn: ({ id, status }: { id: number; status: string }) => api.patchMethodRun(id, { status }), onSuccess: invalidate });
  const remove = useMutation({ mutationFn: (id: number) => api.deleteMethodRun(id), onSuccess: invalidate });
  return (
    <Card>
      <CardHeader title={t('tab.methods')} action={<Link to="/methods"><Button size="sm" variant="primary">{t('methods.open')}</Button></Link>} />
      {runs.length ? (
        <div className="divide-y divide-line">
          {runs.map((r) => (
            <div key={r.id} className="grid gap-2 px-5 py-4">
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-semibold">{r.method_title}</span>
                <Chip tone={r.status === 'active' ? 'active' : r.status === 'done' ? 'ok' : 'warn'}>{t(`methods.run.status.${r.status}`)}</Chip>
                <span className="text-[13px] text-text-3">{fmtDate(r.started_on, lang)}{r.finished_on ? ` – ${fmtDate(r.finished_on, lang)}` : ''}</span>
                <span className="ml-auto flex gap-1">
                  {r.status === 'active' && <Button size="sm" variant="ghost" onClick={() => patch.mutate({ id: r.id, status: 'paused' })}><Pause size={13} />{t('methods.run.pause')}</Button>}
                  {r.status === 'paused' && <Button size="sm" variant="ghost" onClick={() => patch.mutate({ id: r.id, status: 'active' })}><Play size={13} />{t('methods.run.resume')}</Button>}
                  {r.status !== 'done' && <Button size="sm" variant="ghost" onClick={() => patch.mutate({ id: r.id, status: 'done' })}><Square size={13} />{t('methods.run.finish')}</Button>}
                  <Button size="sm" variant="ghost" aria-label={t('common.delete')} onClick={() => remove.mutate(r.id)}><Trash2 size={13} /></Button>
                </span>
              </div>
              <div className="flex items-center gap-3 text-[13px] text-text-2">
                <span className="font-display text-[15px] font-bold text-text">{t('methods.run.day', { day: r.day, days: r.days })}</span>
                <Bar value={r.day} max={r.days} className="max-w-[220px]" tone={r.status === 'done' ? 'success' : 'primary'} />
                <span className="text-text-3">{t('methods.run.steps', { done: r.steps_done, total: r.steps_total })}</span>
              </div>
            </div>
          ))}
        </div>
      ) : <EmptyState title={t('methods.none')} className="py-6" />}
    </Card>
  );
}
