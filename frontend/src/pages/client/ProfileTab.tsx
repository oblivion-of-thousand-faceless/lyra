// Profile: reading first — "Label: value" rows, like an Apple contact card; editing happens in a
// dialog behind a button. The intake form uses document-style fields with no borders. Then consents,
// the safety plan, files, access, payments and the audit log — sections with anchors.
import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { Copy, FileText, Link2, Pencil, Trash2, Upload } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtBytes, fmtDate, fmtDateTime, fmtMoney } from '@/lib/format';
import { useAutosaveForm } from '@/lib/drafts';
import type { Client, Intake } from '@/lib/types';
import { Card, CardHeader, Chip, EmptyState, Skeleton } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { Confirm } from '@/components/ui/Confirm';
import { GrowingTextarea, Input } from '@/components/ui/Field';
import { Status, Switch } from '@/components/ui/Misc';
import { SafetyPlanEditor } from '@/components/domain/Safety';
import { Anchors, Section, useAnchorScroll } from './BetweenTab';

function Row({ label, value }: { label: string; value: React.ReactNode }) {
  if (value === null || value === undefined || value === '') return null;
  return <div className="flex gap-3 py-2 text-[14px]"><span className="w-32 flex-none text-text-3">{label}</span><span className="min-w-0 flex-1 break-words font-medium">{value}</span></div>;
}

export function ProfileTab({ clientId, client, anchor, onEdit }: { clientId: number; client: Client; anchor: string; onEdit: () => void }) {
  const { t, lang } = useT();
  useAnchorScroll(anchor);
  return (
    <div className="grid gap-5 [&>*]:min-w-0">
      <Anchors active={anchor} items={[
        { id: 'contact', label: t('profile.contact') }, { id: 'intake', label: t('tab.intake') }, { id: 'consents', label: t('consent.title') },
        { id: 'safety', label: t('tab.safety') }, { id: 'documents', label: t('tab.documents') }, { id: 'access', label: t('tab.access') },
        { id: 'billing', label: t('tab.billing') }, { id: 'audit', label: t('tab.audit') },
      ]} />
      <div className="grid items-start gap-5 lg:grid-cols-2">
        <Section id="contact">
          <Card>
            <CardHeader title={t('profile.contact')} action={<Button size="sm" onClick={onEdit}><Pencil size={13} />{t('common.edit')}</Button>} />
            <div className="divide-y divide-line px-5 pb-4">
              <Row label={t('client.channel')} value={client.channel ? t(`channel.${client.channel}`) : null} />
              <Row label={t('client.status')} value={t(`status.${client.status}`)} />
              <Row label={t('client.startedOn')} value={client.started_on ? fmtDate(client.started_on, lang, 'd MMMM yyyy') : null} />
              <Row label={t('client.frequency')} value={client.frequency} />
              <Row label={t('client.email')} value={client.email ? <a href={`mailto:${client.email}`} className="text-primary hover:underline">{client.email}</a> : null} />
              <Row label={t('client.phone')} value={client.phone ? <a href={`tel:${client.phone}`} className="text-primary hover:underline">{client.phone}</a> : null} />
              <Row label={t('client.city')} value={[client.city, client.country_code].filter(Boolean).join(', ')} />
              <Row label={t('client.fee')} value={client.fee_default !== null ? fmtMoney(client.fee_default, client.currency, lang) : null} />
              <Row label={t('client.rate')} value={client.rate} />
              <Row label={t('client.risk')} value={client.risk_level ? t(`risk.${client.risk_level}`) : null} />
              <Row label={t('client.tags')} value={client.tags.length ? client.tags.join(', ') : null} />
            </div>
          </Card>
        </Section>
        <Section id="intake"><IntakeSection clientId={clientId} /></Section>
      </div>
      <Section id="consents"><ConsentsSection clientId={clientId} /></Section>
      <Section id="safety"><SafetySection clientId={clientId} /></Section>
      <div className="grid items-start gap-5 lg:grid-cols-2">
        <Section id="documents"><DocumentsSection clientId={clientId} /></Section>
        <Section id="access"><AccessSection clientId={clientId} /></Section>
      </div>
      <Section id="billing"><PackagesSection clientId={clientId} /></Section>
      <Section id="payments"><PaymentsSection clientId={clientId} client={client} /></Section>
      <Section id="audit"><AuditSection clientId={clientId} /></Section>
    </div>
  );
}

function IntakeSection({ clientId }: { clientId: number }) {
  const { t } = useT();
  const { data } = useQuery({ queryKey: keys.intake(clientId), queryFn: () => api.intake(clientId) });
  const form = useAutosaveForm<Intake>(`lyra.intake.${clientId}`, data, (v) => api.saveIntake(clientId, v));
  const v = form.value;
  return (
    <Card>
      <CardHeader title={t('intake.title')} action={<Status status={form.status} t={t} />} />
      {v && (
        <div className="divide-y divide-line px-5 pb-4">
          {(['request', 'expectations', 'context', 'risks', 'attention'] as const).map((k) => (
            <div key={k} className="py-2.5">
              <div className="mb-0.5 text-[13px] font-semibold text-text-2">{t(`intake.${k}`)}</div>
              <GrowingTextarea minRows={1} value={v[k]} placeholder="…" aria-label={t(`intake.${k}`)} onChange={(e) => form.update({ [k]: e.target.value } as Partial<Intake>)} className="text-[15px]" />
            </div>
          ))}
        </div>
      )}
    </Card>
  );
}

function ConsentsSection({ clientId }: { clientId: number }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const { data: consents = [] } = useQuery({ queryKey: keys.consents(clientId), queryFn: () => api.consents(clientId) });
  const grant = useMutation({ mutationFn: (kind: string) => api.grantConsent(clientId, kind), onSuccess: () => qc.invalidateQueries({ queryKey: ['consents', clientId] }) });
  const revoke = useMutation({ mutationFn: (id: number) => api.revokeConsent(id), onSuccess: () => qc.invalidateQueries({ queryKey: ['consents', clientId] }) });
  return (
    <Card>
      <CardHeader title={t('consent.title')} />
      <div className="grid gap-2 px-5 pb-5 sm:grid-cols-2">
        {(['notes', 'recording'] as const).map((kind) => {
          const active = consents.find((c) => c.kind === kind && !c.revoked_at);
          return (
            <div key={kind} className="flex items-center justify-between gap-2 rounded-inner bg-panel-2 px-4 py-3">
              <div>
                <div className="text-[14px] font-medium">{t(`consent.${kind}`)}</div>
                <div className="text-[12px] text-text-3">{active ? `${t('consent.yes')} · ${fmtDate(active.granted_at, lang)}` : t('consent.no')}</div>
              </div>
              {active ? <Button size="sm" variant="ghost" onClick={() => revoke.mutate(active.id)}>{t('consent.revoke')}</Button> : <Button size="sm" onClick={() => grant.mutate(kind)}>{t('consent.grant')}</Button>}
            </div>);
        })}
      </div>
    </Card>
  );
}

function SafetySection({ clientId }: { clientId: number }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: keys.safety(clientId), queryFn: () => api.safetyPlan(clientId) });
  const save = useMutation({ mutationFn: (s: Record<string, string>) => api.saveSafetyPlan(clientId, s), onSuccess: () => { qc.invalidateQueries({ queryKey: keys.safety(clientId) }); qc.invalidateQueries({ queryKey: keys.today }); toast.success(t('common.saved')); } });
  if (!data) return <Skeleton className="h-64" />;
  return (
    <Card>
      <CardHeader title={t('portal.safety.title')} sub={data.updated_at ? `${t('safety.updated')} ${fmtDateTime(data.updated_at, lang)}` : t('safety.missing')} />
      <div className="px-5 pb-5"><SafetyPlanEditor key={data.updated_at ?? 'new'} plan={data} onSave={(s) => save.mutate(s)} busy={save.isPending} /></div>
    </Card>
  );
}

function DocumentsSection({ clientId }: { clientId: number }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const { data = [] } = useQuery({ queryKey: keys.documents(clientId), queryFn: () => api.documents(clientId) });
  const invalidate = () => qc.invalidateQueries({ queryKey: ['documents', clientId] });
  const upload = useMutation({ mutationFn: (f: File) => api.uploadDocument(clientId, f, false), onSuccess: invalidate, onError: (e) => toast.error((e as import('@/lib/api').ApiError).status === 422 ? t('doc.typeNotAllowed') : (e as Error).message) });
  const share = useMutation({ mutationFn: ({ id, v }: { id: number; v: boolean }) => api.patchDocument(id, { shared_with_client: v }), onSuccess: invalidate });
  const remove = useMutation({ mutationFn: (id: number) => api.deleteDocument(id), onSuccess: invalidate });
  const [dropping, setDropping] = useState<{ id: number; name: string } | null>(null);
  return (
    <Card>
      <CardHeader title={t('doc.title')} action={<label className="inline-flex h-8 cursor-pointer items-center gap-2 rounded-full bg-cta px-3 text-xs font-semibold text-cta-ink"><Upload size={13} />{t('doc.upload')}<input type="file" className="hidden" onChange={(e) => { const f = e.target.files?.[0]; if (f) { if (f.size > 25 * 1024 * 1024) toast.error(t('doc.tooBig')); else upload.mutate(f); } e.target.value = ''; }} /></label>} />
      {data.length ? (
        <div className="divide-y divide-line">
          {data.map((d) => (
            <div key={d.id} className="flex items-center gap-3 px-5 py-3">
              <FileText size={18} className="text-text-3" />
              <div className="min-w-0 flex-1"><a href={api.documentUrl(d.id)} className="block truncate font-medium hover:underline">{d.filename}</a><div className="text-xs text-text-3">{fmtBytes(d.size, lang)} · {fmtDate(d.uploaded_at, lang)}</div></div>
              <Switch checked={d.shared_with_client} onCheckedChange={(v) => share.mutate({ id: d.id, v })} label={<span className="text-xs text-text-3">{d.shared_with_client ? t('doc.shared') : t('doc.private')}</span>} />
              <Button variant="ghost" size="icon" onClick={() => setDropping({ id: d.id, name: d.filename })} title={t('common.delete')}><Trash2 size={16} /></Button>
            </div>
          ))}
        </div>
      ) : <EmptyState title={t('doc.none')} className="py-6" />}
      <Confirm open={!!dropping} onOpenChange={(o) => !o && setDropping(null)}
        title={t('doc.deleteTitle')} detail={dropping?.name} busy={remove.isPending}
        onConfirm={() => dropping && remove.mutate(dropping.id)} />
    </Card>
  );
}

export function AccessSection({ clientId, bare }: {
  clientId: number;
  /** Inside a dialog that already carries the title: the frame and the heading are the dialog's. */
  bare?: boolean;
}) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const { data = [] } = useQuery({ queryKey: keys.access(clientId), queryFn: () => api.accessList(clientId) });
  const [fresh, setFresh] = useState<string | null>(null);
  // A new link retires the ones already out, and the toast says how many — the therapist is cutting off
  // whoever still has an old one, and that is worth one sentence at the moment it happens.
  const create = useMutation({
    mutationFn: () => api.createAccess(clientId),
    onSuccess: (r) => {
      setFresh(r.url);
      qc.invalidateQueries({ queryKey: ['access', clientId] });
      if (r.retired > 0) toast.success(t('access.retired', { count: r.retired }));
    },
  });
  const revoke = useMutation({ mutationFn: (id: number) => api.revokeAccess(id), onSuccess: () => qc.invalidateQueries({ queryKey: ['access', clientId] }) });
  // a silent failure here leaves the therapist with a link they cannot read (171px on a phone) and no
  // idea the copy did not happen — on iOS Safari without a secure context that is the ordinary case
  const copy = async () => {
    if (!fresh) return;
    try { await navigator.clipboard.writeText(fresh); toast.success(t('access.copied')); }
    catch { toast.error(t('access.copyFailed')); }
  };
  const now = Date.now();
  return (
    <Card className={bare ? 'border-0 bg-transparent shadow-none' : undefined}>
      <CardHeader title={bare ? '' : t('access.title')} action={<Button size="sm" variant="primary" onClick={() => create.mutate()} loading={create.isPending}><Link2 size={14} />{t('access.create')}</Button>} />
      {fresh && <div className="mx-5 mb-3 flex gap-2 rounded-inner bg-primary-soft p-2"><Input readOnly value={fresh} className="font-mono text-xs" onFocus={(e) => e.target.select()} /><Button variant="accent" onClick={copy}><Copy size={14} />{t('access.copy')}</Button></div>}
      {data.length ? (
        <div className="divide-y divide-line">
          {data.map((a) => { const state = a.revoked_at ? 'revoked' : Date.parse(a.expires_at) < now ? 'expired' : 'active'; return (
            <div key={a.id} className="flex items-center gap-3 px-5 py-3">
              <div className="min-w-0 flex-1"><div className="flex items-center gap-2"><Chip tone={state === 'active' ? 'ok' : 'neutral'}>{t(`access.${state}`)}</Chip><span className="text-xs text-text-3">{t('access.until')} {fmtDate(a.expires_at, lang, 'd MMM yyyy')}</span></div>
                <div className="mt-0.5 text-xs text-text-3">{a.last_used_at ? `${t('access.lastUsed')} ${fmtDateTime(a.last_used_at, lang)}` : t('access.neverUsed')}</div></div>
              {/* the link itself is a credential and is kept hashed: it can be handed over only at the
                  moment it is made. A fresh one retires this one, so the way to a copy is the button above. */}
              {state === 'active' && !fresh && <span className="text-xs text-text-3">{t('access.shownOnce')}</span>}
              {state === 'active' && <Button size="sm" variant="ghost" onClick={() => revoke.mutate(a.id)}>{t('access.revoke')}</Button>}
            </div>); })}
        </div>
      ) : <EmptyState title={t('access.none')} className="py-6" />}
    </Card>
  );
}

/**
 * Blocks of sessions paid for in advance. The client sees what is left of one in their own portal, so
 * this is where "how many do I have" becomes a real answer instead of something both sides remember
 * differently. How many are used is counted from the calendar — a meeting is drawn from a package by
 * pointing the meeting at it, never by typing a number here.
 */
function PackagesSection({ clientId }: { clientId: number }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const { data: rows = [] } = useQuery({ queryKey: ['packages', clientId], queryFn: () => api.sessionPackages(clientId) });
  const [total, setTotal] = useState('8');
  const [note, setNote] = useState('');
  const create = useMutation({
    mutationFn: () => api.createPackage(clientId, { total: Number(total), note }),
    onSuccess: () => { setNote(''); qc.invalidateQueries({ queryKey: ['packages', clientId] }); },
  });
  const remove = useMutation({
    mutationFn: (id: number) => api.deletePackage(id),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['packages', clientId] }),
  });
  const [dropping, setDropping] = useState<number | null>(null);
  return (
    <Card>
      <CardHeader title={t('packages.title')} sub={rows.length ? String(rows.length) : undefined} />
      {rows.length > 0 && (
        <div className="divide-y divide-line">
          {rows.map((p) => (
            <div key={p.id} className="flex items-center gap-3 px-5 py-3">
              <div className="min-w-0 flex-1">
                <div className="font-semibold tabular-nums">{t('packages.left', { count: p.left })}</div>
                <div className="text-[13px] text-text-3">
                  {t('packages.of', { used: p.used, total: p.total })}{p.note ? ` · ${p.note}` : ''} · {fmtDate(p.created_at, lang, 'd MMM yyyy')}
                </div>
              </div>
              <div className="h-2 w-28 flex-none overflow-hidden rounded-full bg-panel-3">
                <div className="h-full rounded-full bg-primary" style={{ width: `${Math.round((p.used / Math.max(1, p.total)) * 100)}%` }} />
              </div>
              <Button variant="ghost" size="icon" aria-label={t('common.delete')} onClick={() => setDropping(p.id)}><Trash2 size={15} /></Button>
            </div>
          ))}
        </div>
      )}
      <form className="flex flex-wrap items-end gap-2 px-5 py-4" onSubmit={(e) => { e.preventDefault(); create.mutate(); }}>
        <label className="grid gap-1 text-[12px] text-text-3">
          {t('packages.howMany')}
          <Input type="number" min={1} max={100} value={total} onChange={(e) => setTotal(e.target.value)} className="w-24" />
        </label>
        <label className="grid min-w-[160px] flex-1 gap-1 text-[12px] text-text-3">
          {t('packages.noteForClient')}
          <Input value={note} onChange={(e) => setNote(e.target.value)} placeholder={t('packages.notePlaceholder')} />
        </label>
        <Button type="submit" variant="primary" loading={create.isPending} disabled={!Number(total)}>{t('packages.add')}</Button>
      </form>
      <Confirm open={dropping !== null} onOpenChange={(o) => !o && setDropping(null)}
        title={t('packages.deleteTitle')} busy={remove.isPending}
        onConfirm={() => dropping !== null && remove.mutate(dropping)} />
    </Card>
  );
}

/** Payment history: read and delete only — a payment is recorded on the session itself. */
function PaymentsSection({ clientId, client }: { clientId: number; client: Client }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const { data: payments = [] } = useQuery({ queryKey: keys.payments(clientId), queryFn: () => api.payments(clientId) });
  const remove = useMutation({ mutationFn: (id: number) => api.deletePayment(id), onSuccess: () => { qc.invalidateQueries({ queryKey: ['payments', clientId] }); qc.invalidateQueries({ queryKey: ['sessions', clientId] }); } });
  const [dropping, setDropping] = useState<number | null>(null);
  const total = payments.reduce((a, p) => a + Number(p.amount), 0);
  return (
    <Card>
      <CardHeader title={t('billing.payments')} sub={payments.length ? `${t('billing.total')}: ${fmtMoney(total, client.currency, lang)}` : undefined} />
      {payments.length ? (
        <div className="divide-y divide-line">
          {payments.map((p) => (
            <div key={p.id} className="flex items-center gap-3 px-5 py-3">
              <div className="w-24 flex-none text-[13px] text-text-3">{fmtDate(p.paid_on, lang, 'd MMM yyyy')}</div>
              <div className="min-w-0 flex-1"><span className="font-semibold tabular-nums">{fmtMoney(p.amount, p.currency, lang)}</span>{p.method && <span className="ml-2 text-[13px] text-text-3">{t(`billing.method.${p.method}`)}</span>}{p.note && <span className="ml-2 text-[13px] text-text-3">· {p.note}</span>}</div>
              <Button variant="ghost" size="icon" aria-label={t('common.delete')} onClick={() => setDropping(p.id)}><Trash2 size={15} /></Button>
            </div>
          ))}
        </div>
      ) : <EmptyState title={t('billing.none')} hint={t('billing.onSessionHint')} className="py-6" />}
      <Confirm open={dropping !== null} onOpenChange={(o) => !o && setDropping(null)}
        title={t('billing.deleteTitle')} busy={remove.isPending}
        onConfirm={() => dropping !== null && remove.mutate(dropping)} />
    </Card>
  );
}

function AuditSection({ clientId }: { clientId: number }) {
  const { t, lang } = useT();
  const { data = [] } = useQuery({ queryKey: keys.audit(clientId), queryFn: () => api.audit(clientId) });
  const [all, setAll] = useState(false);
  const rows = all ? data : data.slice(0, 8);
  return (
    <Card>
      <CardHeader title={t('audit.title')} sub={data.length > 8 ? String(data.length) : undefined} action={data.length > 8 && <Button size="sm" variant="ghost" onClick={() => setAll(!all)}>{all ? t('common.less') : t('common.all')}</Button>} />
      {data.length ? <div className="divide-y divide-line">{rows.map((a) => <div key={a.id} className="flex items-center gap-3 px-5 py-2 text-[14px]"><span className="w-36 text-text-3">{fmtDateTime(a.at, lang)}</span><span className="flex-1">{t(`audit.${a.action}`)}</span><span className="font-mono text-xs text-text-3">{a.ip}</span></div>)}</div> : <EmptyState title={t('common.empty')} className="py-6" />}
    </Card>
  );
}
