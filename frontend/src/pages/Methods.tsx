// Methods — a catalogue in the style of the App Store: a card with a name, one sentence, a duration,
// a price in words and a single action. Paid ones open on request (a place for payment later). A
// therapist writes their own methods or copies one from the catalogue and adapts it (research 5 and 6).
import { useEffect, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { clsx } from 'clsx';
import { CalendarDays, Check, Copy, ExternalLink, Lock, Pencil, Plus, Sparkles, User } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtMoney } from '@/lib/format';
import type { MethodOut } from '@/lib/types';
import { Button } from '@/components/ui/Button';
import { Chip, Skeleton } from '@/components/ui/Card';
import { Sheet } from '@/components/ui/Sheet';
import { ClientPicker } from '@/components/domain/ClientPicker';
import { AppsCatalogue } from './AppsCatalogue';

const KIND_TONE: Record<string, 'active' | 'violet' | 'ok'> = { marathon: 'active', exercise: 'violet', protocol: 'ok' };

export function priceLabel(m: MethodOut, t: (k: string) => string, lang: 'uk' | 'en') {
  return m.price_cents === 0 ? t('methods.free') : fmtMoney(m.price_cents / 100, m.currency, lang);
}

function MethodCard({ m, onOpen }: { m: MethodOut; onOpen: () => void }) {
  const { t, lang } = useT();
  return (
    <button type="button" onClick={onOpen} className="surface group flex flex-col p-5 text-left transition hover:-translate-y-0.5 hover:shadow-[var(--shadow-2)]">
      <div className="flex flex-wrap items-center gap-2">
        <Chip tone={KIND_TONE[m.kind] ?? 'neutral'}>{t(`methods.kind.${m.kind}`)}</Chip>
        <Chip><CalendarDays size={11} />{t('methods.days', { count: m.days })}</Chip>
        {m.mine && <Chip tone="violet"><User size={11} />{t('methods.mine')}</Chip>}
        {m.app_code && <Chip tone="active">{m.app_name}</Chip>}
        {!m.mine && (m.access === 'granted' ? null : m.access === 'requested' ? <Chip tone="warn">{t('methods.access.requested')}</Chip> : <Chip tone="neutral"><Lock size={11} />{priceLabel(m, t, lang)}</Chip>)}
      </div>
      <div className="mt-3 font-display text-[19px] font-bold leading-tight group-hover:text-primary">{m.title}</div>
      <p className="mt-1.5 mb-0 flex-1 text-[14px] leading-relaxed text-text-2">{m.summary}</p>
      <div className="mt-4 flex items-center justify-between text-[13px] text-text-3">
        <span>{m.app_code ? t('methods.byApp.label') : m.mine ? t('methods.editor.stepsCount', { count: m.steps.length }) : m.price_cents === 0 ? t('methods.free') : `${t('methods.price')}: ${priceLabel(m, t, lang)}`}</span>
        {m.runs > 0 && <span>{t('methods.assigned', { count: m.runs })}</span>}
      </div>
    </button>
  );
}

export function MethodsPage() {
  const { t, lang } = useT();
  const nav = useNavigate();
  const qc = useQueryClient();
  const { data, isLoading } = useQuery({ queryKey: keys.methods, queryFn: api.methods });
  const [params, setParams] = useSearchParams();
  const [open, setOpen] = useState<MethodOut | null>(null);
  const [picking, setPicking] = useState(false);
  // after a save the editor returns here with ?open=id — the card opens by itself
  useEffect(() => {
    const want = Number(params.get('open') || 0);
    if (!want || !data) return;
    const m = data.find((x) => x.id === want);
    if (m) { setOpen(m); setParams({}, { replace: true }); }
  }, [params, data, setParams]);
  const request = useMutation({ mutationFn: (id: number) => api.requestMethod(id), onSuccess: (m) => { qc.setQueryData(keys.methods, (list: MethodOut[] | undefined) => list?.map((x) => (x.id === m.id ? m : x))); setOpen(m); toast.success(t('methods.requestSent')); } });
  const copy = useMutation({
    mutationFn: (id: number) => api.copyMethod(id),
    onSuccess: (m) => { qc.invalidateQueries({ queryKey: keys.methods }); setOpen(null); nav(`/methods/${m.id}/edit`); },
    onError: (e) => toast.error((e as Error).message),
  });
  const start = useMutation({
    mutationFn: ({ clientId, methodId }: { clientId: number; methodId: number }) => api.startMethod(clientId, methodId),
    onSuccess: (r) => { qc.invalidateQueries({ queryKey: keys.methods }); qc.invalidateQueries({ queryKey: keys.clientMethods(r.client_id) }); toast.success(t('methods.started')); nav(`/clients/${r.client_id}?tab=methods`); },
    onError: (e) => toast.error((e as { status?: number }).status === 409 ? t('methods.alreadyRunning') : (e as Error).message),
  });
  const groups = ['marathon', 'exercise', 'protocol'] as const;

  return (
    <div className="grid gap-6">
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="m-0 font-display text-[30px] font-extrabold leading-tight tracking-tight">{t('nav.methods')}</h1>
        </div>
        <Button variant="primary" size="lg" className="shadow-[var(--shadow-cta)]" onClick={() => nav('/methods/new')}><Plus size={18} />{t('methods.create')}</Button>
      </header>
      {isLoading && <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">{[0, 1, 2].map((i) => <Skeleton key={i} className="h-56 rounded-card" />)}</div>}
      <AppsCatalogue />
      {(data ?? []).some((m) => m.mine) && (
        <section>
          <div className="mb-3 font-display text-[16px] font-bold">{t('methods.group.mine')}</div>
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">{(data ?? []).filter((m) => m.mine).map((m) => <MethodCard key={m.id} m={m} onOpen={() => setOpen(m)} />)}</div>
        </section>
      )}
      {groups.map((g) => {
        const list = (data ?? []).filter((m) => m.kind === g && !m.mine);
        if (!list.length) return null;
        return (
          <section key={g}>
            <div className="mb-3 font-display text-[16px] font-bold">{t(`methods.group.${g}`)}</div>
            <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">{list.map((m) => <MethodCard key={m.id} m={m} onOpen={() => setOpen(m)} />)}</div>
          </section>
        );
      })}

      <Sheet open={!!open} onOpenChange={(o) => !o && setOpen(null)} title={open?.title ?? ''} width="lg"
        header={open && (
          <div className="px-6 pb-5 pt-7" style={{ background: 'var(--hero-grad)' }}>
            <div className="flex flex-wrap items-center gap-2">
              <Chip tone={KIND_TONE[open.kind] ?? 'neutral'}>{t(`methods.kind.${open.kind}`)}</Chip>
              <Chip>{t('methods.days', { count: open.days })}</Chip>
              {open.app_code && <Chip tone="active">{open.app_name}</Chip>}
              <Chip>{t('methods.price')}: {priceLabel(open, t, lang)}</Chip>
            </div>
            <div className="mt-3 font-display text-[24px] font-extrabold leading-tight">{open.title}</div>
            <p className="mt-1.5 mb-0 max-w-[60ch] text-[15px] text-text-2">{open.summary}</p>
            <div className="mt-4 flex flex-wrap gap-2">
              {open.access === 'granted'
                ? <Button variant="primary" className="shadow-[var(--shadow-cta)]" onClick={() => setPicking(true)}>
                    <Sparkles size={16} />{open.app_code ? t('methods.byApp.assign') : t('methods.assign')}
                  </Button>
                : open.access === 'requested'
                  ? <Button variant="secondary" disabled><Check size={16} />{t('methods.access.requested')}</Button>
                  : <Button variant="primary" onClick={() => request.mutate(open.id)} loading={request.isPending}><Lock size={16} />{t('methods.requestAccess')}</Button>}
              {/* the app itself, for the therapist who licensed it: their own space, the full product,
                  at the app's own address — a door of their own, not a client's (Taras, 2026-09-22) */}
              {open.app_code && open.access === 'granted' && <MyApp code={open.app_code} name={open.app_name ?? open.app_code} />}
              {open.mine
                ? <Button variant="secondary" onClick={() => nav(`/methods/${open.id}/edit`)}><Pencil size={16} />{t('common.edit')}</Button>
                : open.access === 'granted' && !open.app_code
                  && <Button variant="secondary" onClick={() => copy.mutate(open.id)} loading={copy.isPending}><Copy size={16} />{t('methods.copy')}</Button>}
            </div>
          </div>
        )}>
        {open && (
          <div className="px-6 py-5">
            {open.habits.length > 0 && (
              <div className="mb-5">
                <div className="mb-2 font-display text-[15px] font-bold">{t('methods.editor.habits')}</div>
                <div className="flex flex-wrap gap-2">
                  {open.habits.map((h, i) => <Chip key={i}>{h.icon ? `${h.icon} ` : ''}{h.title} · {h.days_per_week === 7 ? t('habit.daily') : `${h.days_per_week} ${t('habit.perWeek')}`}</Chip>)}
                </div>
              </div>
            )}
            {open.steps.length > 0 && (
              <>
                <div className="mb-3 font-display text-[15px] font-bold">{t('methods.steps')} <span className="font-sans text-[13px] font-normal text-text-3">· {open.steps.length}</span></div>
                <ol className="m-0 grid list-none gap-3 p-0">
                  {open.steps.map((s) => (
                    <li key={s.day} className="grid grid-cols-[52px_1fr] gap-3">
                      <div className="rounded-inner bg-panel-2 py-2 text-center"><div className="text-[10px] font-semibold uppercase text-text-3">{t('methods.day')}</div><div className="font-display text-[18px] font-extrabold leading-none">{s.day}</div></div>
                      <div><div className={clsx('font-semibold', 'text-[14px]')}>{s.title.replace(/^.*?·\s*/, '')}</div><div className="text-[14px] text-text-2">{s.text}</div></div>
                    </li>
                  ))}
                </ol>
              </>
            )}
          </div>
        )}
      </Sheet>
      <ClientPicker open={picking} onOpenChange={setPicking} title={t('methods.assignTo')}
        onPick={(c) => {
          if (!open) return;
          // a method an app delivers is handed over by connecting the client to that app, which
          // happens in their card — so that is where picking a client leads
          if (open.app_code) nav(`/clients/${c.id}?tab=apps`);
          else start.mutate({ clientId: c.id, methodId: open.id });
        }} />
    </div>
  );
}

/** «Відкрити {app}»: made on the first press, the same link ever after. */
function MyApp({ code, name }: { code: string; name: string }) {
  const { t } = useT();
  const qc = useQueryClient();
  const { data } = useQuery({ queryKey: ['my-app', code], queryFn: () => api.myApp(code) });
  const open = useMutation({
    mutationFn: () => api.openMyApp(code),
    onSuccess: (r) => { qc.setQueryData(['my-app', code], r); window.open(r.url, '_blank', 'noopener'); },
    onError: (e) => toast.error((e as Error).message),
  });
  if (data && !data.allowed) return null;
  if (data?.url) return <Button variant="secondary" onClick={() => window.open(data.url, '_blank', 'noopener')}><ExternalLink size={16} />{t('methods.myApp', { app: name })}</Button>;
  return <Button variant="secondary" onClick={() => open.mutate()} loading={open.isPending}><ExternalLink size={16} />{t('methods.myApp', { app: name })}</Button>;
}
