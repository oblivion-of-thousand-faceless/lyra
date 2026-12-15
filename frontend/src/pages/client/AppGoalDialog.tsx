/**
 * A goal the therapist sets inside the client's app.
 *
 * Everything the therapist could write into a connected app used to be decided once, at the moment of
 * connecting: the programme's length, its rest day, one sentence of introduction. After that a method
 * delivered by an app was a method they could start and then only watch — which makes the app a link
 * to a website rather than a place the work happens.
 *
 * The areas come from the app, in the app's own words, because they are the app's. And the app marks
 * the goal as the therapist's: a person is entitled to know which of the things on their list
 * somebody else chose for them, and when they later decide to drop one, that answer matters more
 * than the goal did.
 */
import { useMutation, useQuery } from '@tanstack/react-query';
import { toast } from 'sonner';
import { useEffect, useState } from 'react';
import { api } from '@/lib/api';
import { useT } from '@/lib/i18n';
import { Dialog } from '@/components/ui/Dialog';
import { Field, Input, Select } from '@/components/ui/Field';
import { Button } from '@/components/ui/Button';
import { Segmented } from '@/components/ui/Misc';

export function AppGoalDialog({ linkId, appName, open, onOpenChange }:
  { linkId: number | null; appName: string; open: boolean; onOpenChange: (o: boolean) => void }) {
  const { t } = useT();
  const [title, setTitle] = useState('');
  const [area, setArea] = useState('');
  const [priority, setPriority] = useState('2');
  useEffect(() => { if (open) { setTitle(''); setArea(''); setPriority('2'); } }, [open]);

  const { data: areas = [] } = useQuery({
    queryKey: ['app-areas', linkId],
    queryFn: () => api.appAreas(linkId!),
    enabled: open && linkId != null,
  });

  const add = useMutation({
    mutationFn: () => api.addAppGoal(linkId!, { title: title.trim(), area: area || undefined, priority: Number(priority) }),
    onSuccess: () => { onOpenChange(false); toast.success(t('apps.goalSet')); },
    onError: (e) => toast.error((e as Error).message),
  });

  return (
    <Dialog open={open} onOpenChange={onOpenChange} title={t('apps.goalTitle', { app: appName })}>
      <form className="grid gap-3" onSubmit={(e) => { e.preventDefault(); if (title.trim()) add.mutate(); }}>
        <Field label={t('apps.goalWhat')}>
          <Input value={title} onChange={(e) => setTitle(e.target.value)} maxLength={200} autoFocus
            placeholder={t('apps.goalPlaceholder')} />
        </Field>
        {areas.length > 0 && (
          <Field label={t('apps.goalArea')}>
            <Select value={area} onChange={(e) => setArea(e.target.value)}>
              <option value="">{t('apps.goalAreaAny')}</option>
              {areas.map((a) => <option key={a.key} value={a.key}>{a.name}</option>)}
            </Select>
          </Field>
        )}
        <Segmented label={t('apps.goalPriority')} value={priority} onChange={setPriority}
          options={[1, 2, 3].map((n) => ({
            value: String(n),
            // the glyph is the whole label, so a screen reader would have read «black star, black star»
            label: <span aria-label={t('apps.goalWeight', { n })}>{'★'.repeat(n)}</span>,
          }))} />
        <Button type="submit" variant="primary" loading={add.isPending} disabled={!title.trim()}>{t('common.add')}</Button>
      </form>
    </Dialog>
  );
}
