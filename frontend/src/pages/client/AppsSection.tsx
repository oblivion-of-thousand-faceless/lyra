// The client's external apps: LYRA is the hub, and an app is a separate product.
// The therapist connects one, sees a short progress summary, and can revoke and re-grant access.
// After a revocation the client keeps the app for a few days and can take the space over for themselves
// (research 7, Taras's funnel 2026-09-17).
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { useState } from 'react';
import { Eye, Link2, RefreshCw, RotateCcw, SlidersHorizontal, Target, Unlink } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtDate } from '@/lib/format';
import type { AppOut } from '@/lib/types';
import { Button } from '@/components/ui/Button';
import { Card, CardHeader, Chip } from '@/components/ui/Card';
import { Bar } from '@/components/ui/Charts';
import { AppSetupDialog } from './AppSetupDialog';
import { AppGoalDialog } from './AppGoalDialog';
import { AppPreviewDialog } from './AppPreviewDialog';

function stateChip(a: AppOut, t: (k: string, v?: Record<string, string | number>) => string) {
  const status = a.progress?.status;
  if (a.connected && status === 'personal') return <Chip tone="violet">{t('apps.state.personal')}</Chip>;
  if (a.connected) return <Chip tone="ok">{t('apps.state.connected')}</Chip>;
  if (status === 'grace' && a.progress?.days_left != null) return <Chip tone="warn">{t('apps.state.grace', { days: a.progress.days_left })}</Chip>;
  if (status === 'locked') return <Chip tone="neutral">{t('apps.state.locked')}</Chip>;
  if (a.reopenable) return <Chip tone="warn">{t('apps.state.revoked')}</Chip>;
  return a.ready ? <Chip>{t('apps.state.available')}</Chip> : <Chip tone="warn">{t('apps.state.offline')}</Chip>;
}

export function AppsSection({ clientId }: { clientId: number }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const { data = [] } = useQuery({ queryKey: keys.clientApps(clientId), queryFn: () => api.clientApps(clientId) });
  const invalidate = () => qc.invalidateQueries({ queryKey: keys.clientApps(clientId) });
  const [setupFor, setSetupFor] = useState<AppOut | null>(null);
  const [goalFor, setGoalFor] = useState<AppOut | null>(null);
  const [previewFor, setPreviewFor] = useState<AppOut | null>(null);
  const connect = useMutation({
    mutationFn: ({ code, p }: { code: string; p?: { capabilities?: Record<string, boolean>; setup?: Record<string, unknown> } }) => api.connectApp(clientId, code, p),
    onSuccess: () => { invalidate(); setSetupFor(null); toast.success(t('apps.connected')); },
    onError: (e) => toast.error((e as Error).message),
  });
  const rights = useMutation({
    mutationFn: ({ id, capabilities }: { id: number; capabilities: Record<string, boolean> }) => api.appCapabilities(id, capabilities),
    onSuccess: () => { invalidate(); setSetupFor(null); toast.success(t('apps.rightsSaved')); },
    onError: (e) => toast.error((e as Error).message),
  });
  const restore = useMutation({
    mutationFn: ({ id, name }: { id: number; name: string }) => api.restoreAppCapability(id, name),
    onSuccess: (rows) => { qc.setQueryData(keys.clientApps(clientId), rows); toast.success(t('apps.right.restored')); },
    onError: (e) => toast.error((e as Error).message),
  });
  const revoke = useMutation({ mutationFn: (id: number) => api.revokeApp(id), onSuccess: () => { invalidate(); toast.success(t('apps.revoked')); },
    // the app has to hear it: until it does, access is not closed and the screen must not say it is
    onError: () => toast.error(t('apps.revokeFailed')) });
  // the app's state is cached for five minutes; the button asks for it right now
  const refresh = useMutation({ mutationFn: () => api.clientApps(clientId, true), onSuccess: (rows) => qc.setQueryData(keys.clientApps(clientId), rows) });

  return (
    <Card>
      <CardHeader title={t('apps.title')}
        action={data.some((a) => a.connected) && <Button size="sm" variant="ghost" onClick={() => refresh.mutate()} loading={refresh.isPending}><RefreshCw size={14} />{t('apps.refresh')}</Button>} />
      <div className="divide-y divide-line">
        {data.map((a) => {
          const p = a.progress?.program ?? null;
          const facts = a.progress;
          return (
            <div key={a.code} className="grid gap-2 px-5 py-4">
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-semibold">{a.name}</span>
                {stateChip(a, t)}
                {a.connected && a.connected_at && <span className="text-[13px] text-text-3">{t('apps.since', { date: fmtDate(a.connected_at, lang, 'd MMMM') })}</span>}
                {!a.connected && a.revoked_at && <span className="text-[13px] text-text-3">{t('apps.closed', { date: fmtDate(a.revoked_at, lang, 'd MMMM') })}</span>}
                <span className="ml-auto flex flex-wrap gap-2">
                  {a.connected ? (
                    <>
                      {/* also for a connected app: the «Відкрити» that used to be here opened the
                          client's own space with their token in the address bar, and removing it left
                          the therapist with no way to look at the app at all */}
                      {a.manifest?.preview !== false && <Button size="sm" variant="ghost" onClick={() => setPreviewFor(a)}><Eye size={14} />{t('apps.preview')}</Button>}
                      {/* only what this app says a therapist can set inside it, and called what the app calls it */}
                      {(a.manifest ? a.manifest.prescriptions?.filter((x) => x.key === 'goal') ?? [] : [{ key: 'goal', label: null }]).map((x) => (
                        <Button key={x.key} size="sm" variant="secondary" onClick={() => setGoalFor(a)}><Target size={14} />{x.label?.[lang] ?? t('apps.goal')}</Button>
                      ))}
                      <Button size="sm" variant="ghost" onClick={() => setSetupFor(a)}><SlidersHorizontal size={14} />{t('apps.editRights')}</Button>
                      <Button size="sm" variant="ghost" onClick={() => revoke.mutate(a.link_id!)}><Unlink size={14} />{t('apps.revoke')}</Button>
                    </>
                  ) : a.reopenable ? (
                    <Button size="sm" variant="primary" loading={connect.isPending} onClick={() => connect.mutate({ code: a.code })}><RotateCcw size={14} />{t('apps.reopen')}</Button>
                  ) : (
                    <>
                      {/* what the client will see, before the therapist gives it to them */}
                      <Button size="sm" variant="ghost" disabled={!a.ready} onClick={() => setPreviewFor(a)}><Eye size={14} />{t('apps.preview')}</Button>
                      <Button size="sm" variant="primary" disabled={!a.ready} onClick={() => setSetupFor(a)}><Link2 size={14} />{t('apps.connect')}</Button>
                    </>
                  )}
                </span>
              </div>
              <div className="text-[14px] text-text-2">{a.summary}</div>
              {p && (
                <div className="flex flex-wrap items-center gap-3 rounded-inner bg-panel-2 px-4 py-3 text-[14px]">
                  <span className="font-semibold">{p.name}</span>
                  <span className="font-display text-[15px] font-bold tabular-nums">{t('methods.run.day', { day: p.day, days: p.length })}</span>
                  <Bar value={p.day} max={p.length} className="max-w-[180px] flex-1" />
                  <span className="text-text-3">{t('apps.adherence')}: <b className="text-text-2">{p.adherence}%</b></span>
                  {(p.attempt ?? 1) > 1 && <Chip tone="warn">{t('apps.attempt', { n: p.attempt ?? 1 })}</Chip>}
                </div>
              )}
              {a.connected && facts?.capabilities && (
                <div className="flex flex-wrap gap-1.5">
                  {/* named by the app: LYRA has no list of rights of its own to fall out of date */}
                  {(a.manifest?.capabilities ?? []).filter((r) => facts.capabilities![r.key])
                    .map((r) => <Chip key={r.key} tone="neutral">{r.label?.[lang] ?? r.key}</Chip>)}
                </div>
              )}
              {facts?.facts?.length ? (
                // the app's own facts, in its own words — whatever a second app counts, it shows up here
                <div className="flex flex-wrap gap-x-4 gap-y-1 text-[13px] text-text-3">
                  {facts.facts.filter((f) => f.key !== 'adherence' || !p).map((f) => (
                    <span key={f.key}>{f.label?.[lang] ?? f.key}: <b className="text-text-2">{f.value}</b></span>
                  ))}
                  {facts.last_day_on && <span>{t('apps.lastDay')}: <b className="text-text-2">{fmtDate(facts.last_day_on, lang, 'd MMMM')}</b></span>}
                </div>
              ) : facts && (facts.days_logged != null || facts.goals) && (
                <div className="flex flex-wrap gap-x-4 gap-y-1 text-[13px] text-text-3">
                  {facts.goals && <span>{t('apps.goals')}: <b className="text-text-2">{facts.goals.active}</b>{facts.goals.achieved ? ` · ${t('apps.goalsDone', { n: facts.goals.achieved })}` : ''}</span>}
                  {facts.days_logged != null && <span>{t('apps.daysLogged')}: <b className="text-text-2">{facts.days_logged}</b></span>}
                  {facts.metrics_logged ? <span>{t('apps.metrics')}: <b className="text-text-2">{facts.metrics_logged}</b></span> : null}
                  {facts.last_day_on && <span>{t('apps.lastDay')}: <b className="text-text-2">{fmtDate(facts.last_day_on, lang, 'd MMMM')}</b></span>}
                </div>
              )}
            </div>
          );
        })}
      </div>
      {/* mounted only with an app in hand, and keyed by it: the dialog reads the current rights once,
          so a dialog that existed before the app was chosen would keep showing the defaults */}
      {setupFor && <AppSetupDialog key={`${setupFor.code}-${setupFor.link_id ?? 0}`} app={setupFor} open onOpenChange={(o) => !o && setSetupFor(null)}
        busy={connect.isPending || rights.isPending}
        onSubmit={(p) => {
          if (!setupFor) return;
          if (setupFor.connected && setupFor.link_id) rights.mutate({ id: setupFor.link_id, capabilities: p.capabilities });
          else connect.mutate({ code: setupFor.code, p });
        }}
        onRestore={(name) => { if (setupFor?.link_id) restore.mutate({ id: setupFor.link_id, name }); }} />}

      {goalFor?.link_id && <AppGoalDialog linkId={goalFor.link_id} appName={goalFor.name} open
        onOpenChange={(o) => !o && setGoalFor(null)} />}

      {previewFor && <AppPreviewDialog key={previewFor.code} code={previewFor.code} appName={previewFor.name} open
        onOpenChange={(o) => !o && setPreviewFor(null)} />}
    </Card>
  );
}
