// A session is a writing surface, not a form (research 5). One column, like Apple Notes and Docs:
// a header with the person and the parameter pills, "last time" as a quote, the document with the
// talking points and the note's sections, goals and homework at the bottom. Autosave and the
// localStorage draft stay; "Save" (⌘S) writes and returns to the person. There is no signature and
// no timer: Meet/Zoom hold the session's time, and the note here is for the therapist, not the payer.
import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { clsx } from 'clsx';
import { AlertCircle, ArrowLeft, ArrowRight, Check, ClipboardList, Clock, Mic, Sparkles, Trash2 } from 'lucide-react';
import { api, ApiError } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { useDictation } from '@/lib/dictation';
import { fmtDate, fmtMoney } from '@/lib/format';
import { latestPerInstrument, measureLabel } from '@/lib/measures';
import { useAutosaveForm } from '@/lib/drafts';
import type { Session } from '@/lib/types';
import { Card, Chip, EmptyState } from '@/components/ui/Card';
import { Avatar } from '@/components/ui/Avatar';
import { Button } from '@/components/ui/Button';
import { GrowingTextarea } from '@/components/ui/Field';
import { Segmented } from '@/components/ui/Misc';
import { Dialog } from '@/components/ui/Dialog';
import { DatePicker } from '@/components/ui/DatePicker';
import { GoalList } from '@/components/domain/GoalList';
import { HomeworkList } from '@/components/domain/HomeworkList';

type Form = { held_on: string; duration_min: number | null; raw_notes: string; protocol: Record<string, string>; risk_level: string; risk_note: string; fee: number | null; template: string };

const fromSession = (s: Session): Form => ({
  held_on: s.held_on, duration_min: s.duration_min, raw_notes: s.raw_notes, template: s.template,
  protocol: Object.fromEntries(s.section_keys.map((k) => [k, s.protocol?.[k] ?? ''])), risk_level: s.risk_level, risk_note: s.risk_note, fee: s.fee,
});

/** Parameter pill: "Label: value", where the value is a field that does not look like a field until you touch it. */
function Pill({ icon, label, children, className }: { icon?: React.ReactNode; label: string; children: React.ReactNode; className?: string }) {
  return (
    <label className={clsx('inline-flex h-9 items-center gap-1.5 pill bg-panel px-3.5 text-[13px] font-semibold [box-shadow:var(--elev)] transition-shadow focus-within:ring-4 focus-within:ring-primary-soft', className)}>
      {icon && <span className="text-text-3">{icon}</span>}
      <span className="text-text-3">{label}:</span>
      {children}
    </label>
  );
}
const pillInput = 'bg-transparent font-semibold text-text outline-none tabular-nums';

/** Save state in words: quiet grey while all is well; amber when something is unsaved; red if the write failed. */
function SaveState({ status, t }: { status: 'idle' | 'dirty' | 'saving' | 'error'; t: (k: string) => string }) {
  const cls = status === 'error' ? 'text-danger' : status === 'dirty' ? 'text-warning' : 'text-text-3';
  const text = status === 'saving' ? t('common.saving') : status === 'error' ? t('session.saveFailed') : status === 'dirty' ? t('common.unsaved') : t('common.saved');
  return <span className={clsx('inline-flex items-center gap-1 text-[13px] font-medium', cls)}>{status === 'idle' && <Check size={14} />}{status === 'error' && <AlertCircle size={14} />}{text}</span>;
}

export function SessionPage() {
  const { id, sid } = useParams();
  const clientId = Number(id);
  const { t, lang } = useT();
  const nav = useNavigate();
  const qc = useQueryClient();
  const { data: session } = useQuery({ queryKey: keys.session(sid!), queryFn: () => api.session(sid!) });
  const { data: client } = useQuery({ queryKey: keys.client(clientId), queryFn: () => api.client(clientId) });
  const { data: ctx } = useQuery({ queryKey: keys.sessionContext(sid!), queryFn: () => api.sessionContext(sid!) });
  const { data: sessions = [] } = useQuery({ queryKey: keys.sessions(clientId), queryFn: () => api.sessions(clientId) });
  const { data: goals = [] } = useQuery({ queryKey: keys.goals(clientId), queryFn: () => api.goals(clientId) });
  const { data: homework = [] } = useQuery({ queryKey: keys.homework(clientId), queryFn: () => api.homework(clientId) });
  const { data: notes = [] } = useQuery({ queryKey: keys.notes({ client_id: clientId }), queryFn: () => api.notes({ client_id: clientId }) });
  const serverForm = useMemo(() => (session ? fromSession(session) : undefined), [session]);

  const save = useCallback(async (v: Form) => {
    const s = await api.patchSession(Number(sid), v);
    qc.setQueryData(keys.session(sid!), s);
    return fromSession(s);
  }, [sid, qc]);
  const form = useAutosaveForm<Form>(`lyra.session.${sid}`, serverForm, save);
  const v = form.value;

  const refresh = (s: Session) => { qc.setQueryData(keys.session(sid!), s); form.setValue(fromSession(s)); };
  const generate = useMutation({
    mutationFn: async () => { await form.flush(); return api.generateProtocol(Number(sid), false); },
    onSuccess: (r) => {
      refresh(r.session);
      if (r.reason === 'cap_reached') toast.warning(t('session.capReached'));
      else if (r.reason === 'llm_failed') toast.warning(t('session.llmFailed'));
      else if (r.reason === 'ai_disabled') toast.message(t('session.aiDisabled'));
    },
    onError: (e) => toast.error((e as Error).message),
  });
  // payment lives on the session: no separate "Payments" section is needed for it
  const pay = useMutation({ mutationFn: (p: Record<string, unknown>) => api.patchSession(Number(sid), p), onSuccess: refresh, onError: (e) => toast.error((e as Error).message) });
  const remove = useMutation({ mutationFn: () => api.deleteSession(Number(sid)), onSuccess: () => { qc.invalidateQueries({ queryKey: ['sessions', clientId] }); nav(`/clients/${clientId}?tab=sessions`); } });
  const fromDraft = useMutation({ mutationFn: async () => { await form.flush(); return api.homeworkFromDraft(Number(sid)); }, onSuccess: (r) => { qc.invalidateQueries({ queryKey: ['homework', clientId] }); toast.success(r.length ? t('hw.created', { n: r.length }) : t('hw.nothingNew')); }, onError: (e) => toast.error((e as ApiError).status === 422 ? t('hw.draftEmpty') : (e as Error).message) });
  const attachNote = useMutation({ mutationFn: (noteId: number) => api.attachNote(noteId, clientId, Number(sid)), onSuccess: () => qc.invalidateQueries({ queryKey: ['notes'] }) });
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [showPrev, setShowPrev] = useState(false);

  const appendRaw = useCallback((text: string) => form.setValue((f) => (f ? { ...f, raw_notes: `${f.raw_notes.trimEnd()}${f.raw_notes.trim() ? '\n' : ''}${text}` } : f)), [form]);
  const dictation = useDictation(lang, appendRaw);

  // "Save" writes everything and returns to the person; ⌘S does the same from the keyboard
  const saveAndClose = useCallback(async () => {
    await form.flush();
    qc.invalidateQueries({ queryKey: ['sessions', clientId] }); qc.invalidateQueries({ queryKey: ['today'] });
    toast.success(t('common.saved'));
    nav(`/clients/${clientId}?tab=sessions`);
  }, [form, qc, clientId, nav, t]);
  useEffect(() => {
    const h = (e: KeyboardEvent) => { if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 's') { e.preventDefault(); saveAndClose(); } };
    window.addEventListener('keydown', h); return () => window.removeEventListener('keydown', h);
  }, [saveAndClose]);

  if (!session || !v || !client) return <div className="text-text-3">{t('common.loading')}</div>;
  const sectionKeys = session.section_keys;
  const loose = notes.filter((n) => !n.session_id);
  const sessionHw = homework.filter((h) => h.session_id === session.id);
  const generated = session.protocol_generated;
  const activeGoals = goals.filter((g) => g.status === 'active');
  // the session's ordinal number: the list runs from newest to oldest
  const ordinal = sessions.length ? sessions.length - sessions.findIndex((s) => s.id === session.id) : 0;
  const prevBrief = ctx?.previous
    ? (Object.keys(ctx.previous.sections).length
      ? Object.entries(ctx.previous.sections).filter(([k, val]) => val && k !== 'homework_draft').map(([k, val]) => `${t(`section.${k}`)}: ${val}`).join('\n')
      : ctx.previous.raw_notes)
    : '';
  const RISKS = ['', 'low', 'medium', 'high'] as const;

  return (
    <div className="mx-auto grid max-w-[880px] gap-5">
      <div className="flex items-center gap-2">
        <Link to={`/clients/${clientId}`} className="inline-flex items-center gap-1.5 rounded-full px-3 py-1.5 text-sm font-semibold text-text-2 hover:bg-panel-3"><ArrowLeft size={16} />{client.name}</Link>
        <div className="ml-auto flex items-center gap-3" data-print-hide>
          <SaveState status={form.status} t={t} />
          {/* a clinical record is asked for on paper — by a client, an insurer, a court — and until now
              the only way to produce one was a screenshot. The print stylesheet does the rest. */}
          <Button onClick={() => window.print()}>{t('session.print')}</Button>
          <Button variant="primary" className="shadow-[var(--shadow-cta)]" onClick={saveAndClose} loading={form.status === 'saving'}><Check size={16} />{t('common.save')}</Button>
        </div>
      </div>

      {/* session header: the person, the date in words, the parameters as pills */}
      <section className="surface px-6 py-6 md:px-8" style={{ background: 'var(--hero-grad)' }}>
        <div className="flex items-center gap-4">
          <Avatar name={client.name} size="xl" />
          <div className="min-w-0">
            <h1 className="m-0 font-display text-[26px] font-extrabold leading-tight tracking-tight">{client.name}</h1>
            <div className="mt-0.5 text-[15px] text-text-2">{ordinal ? `${t('session.ordinal', { n: ordinal })} · ` : ''}{fmtDate(v.held_on, lang, 'EEEE, d MMMM yyyy')}</div>
          </div>
        </div>
        <div className="mt-5 flex flex-wrap gap-2">
          <Pill label={t('session.date')}><DatePicker variant="pill" value={v.held_on} onChange={(held_on) => form.update({ held_on })} presets="session" label={t('session.date')} pattern="d MMM yyyy" /></Pill>
          <Pill icon={<Clock size={14} />} label={t('session.durationShort')}><input type="number" min={0} max={600} value={v.duration_min ?? ''} onChange={(e) => form.update({ duration_min: e.target.value === '' ? null : Number(e.target.value) })} className={clsx(pillInput, 'w-12')} aria-label={t('session.duration')} /><span className="text-text-3">{t('common.min')}</span></Pill>
          <Pill label={t('session.template')}>
            <select value={v.template} onChange={(e) => form.update({ template: e.target.value })} className={clsx(pillInput, 'cursor-pointer appearance-none pr-1')}>
              {['protocol', 'soap', 'dap', 'birp'].map((x) => <option key={x} value={x}>{t(`template.${x}`)}</option>)}
            </select>
          </Pill>
          <Pill label={t('session.fee')}><input type="number" min={0} value={v.fee ?? ''} onChange={(e) => form.update({ fee: e.target.value === '' ? null : Number(e.target.value) })} className={clsx(pillInput, 'w-16')} aria-label={t('session.fee')} /><span className="text-text-3">{client.currency}</span></Pill>
          <button type="button" onClick={() => pay.mutate({ paid: !session.paid_at })}
            className={clsx('inline-flex h-9 items-center gap-1.5 pill px-3.5 text-[13px] font-semibold [box-shadow:var(--elev)] transition-colors', session.paid_at ? 'bg-success-soft text-success' : 'bg-panel/80 text-text-2 hover:bg-panel')}>
            {session.paid_at && <Check size={14} />}{t('home.paid')}: {session.paid_at ? t('common.yes') : t('common.no')}
          </button>
          {session.paid_at && (
            <Pill label={t('session.paidAmount')}>
              <input type="number" min={0} className={clsx(pillInput, 'w-16')} aria-label={t('session.paidAmount')} defaultValue={session.paid_amount ?? session.fee ?? ''} key={session.paid_amount ?? 'none'}
                onBlur={(e) => { const amount = e.target.value === '' ? null : Number(e.target.value); if (amount !== session.paid_amount) pay.mutate({ paid_amount: amount }); }} />
              <span className="text-text-3">{client.currency}</span>
            </Pill>
          )}
        </div>
      </section>

      {/* last time — the quote you read before you start writing */}
      {ctx && (ctx.previous ? (
        <section className="rounded-card bg-panel-2 px-5 py-4 md:px-6">
          <div className="flex flex-wrap items-baseline justify-between gap-2">
            <div className="font-display text-[15px] font-bold">{t('session.lastTime')} <span className="font-sans text-[13px] font-normal text-text-3">· {fmtDate(ctx.previous.held_on, lang, 'd MMMM')}</span></div>
            <Link to={`/clients/${clientId}/sessions/${ctx.previous.id}`} className="inline-flex items-center gap-1 text-[13px] font-semibold text-primary hover:underline">{t('session.openPrevious')}<ArrowRight size={13} /></Link>
          </div>
          {prevBrief
            ? <p className={clsx('mt-2 mb-0 whitespace-pre-wrap text-[15px] leading-relaxed text-text-2', !showPrev && 'line-clamp-3')}>{prevBrief}</p>
            : <p className="mt-2 mb-0 text-[15px] text-text-3">{t('session.noProtocol')}</p>}
          {prevBrief.length > 220 && <button type="button" className="mt-1 text-[13px] font-semibold text-primary hover:underline" onClick={() => setShowPrev(!showPrev)}>{showPrev ? t('common.less') : t('common.more')}</button>}
          {ctx.measures.length > 0 && <div className="mt-3 flex flex-wrap gap-1.5">{latestPerInstrument(ctx.measures).map((m, i) => <Chip key={i}>{measureLabel(t, m)}</Chip>)}</div>}
        </section>
      ) : (
        <div className="px-1 text-[13px] text-text-3">{t('session.noPrevious')}</div>
      ))}

      {/* the document */}
      <Card className="px-6 py-6 md:px-8">
        <h2 className="m-0 font-display text-[18px] font-bold">{t('session.rawNotes')}</h2>
        <GrowingTextarea minRows={5} value={v.raw_notes} placeholder={t('session.rawPlaceholder')} onChange={(e) => form.update({ raw_notes: e.target.value })} className="mt-2" />
        {dictation.interim && <div className="mt-1 text-[15px] italic text-text-3">{dictation.interim}…</div>}
        <div className="mt-3 flex flex-wrap items-center gap-2">
          {dictation.supported && (
            <Button size="sm" data-print-hide variant={dictation.active ? 'accent' : 'secondary'} onClick={dictation.toggle}>
              <Mic size={14} className={dictation.active ? 'animate-pulse' : ''} />{dictation.active ? t('session.stop') : t('session.dictate')}
            </Button>
          )}
          <Button size="sm" data-print-hide variant="accent" disabled={!v.raw_notes.trim()} loading={generate.isPending} onClick={() => generate.mutate()}><Sparkles size={14} />{generate.isPending ? t('session.generating') : t('session.generate')}</Button>
        </div>
        {loose.length > 0 && (
          <div className="mt-4 rounded-inner bg-panel-2 px-4 py-3">
            <div className="text-[13px] font-semibold text-text-2">{t('session.looseNotes')}</div>
            <div className="mt-1.5 grid gap-1 [&>*]:min-w-0">
              {loose.map((n) => (
                <div key={n.id} className="flex items-center gap-2 text-[14px]"><span className="min-w-0 flex-1 truncate">{n.text}</span><button type="button" className="flex-none text-[13px] font-semibold text-primary hover:underline" onClick={() => { appendRaw(n.text); attachNote.mutate(n.id); }}>+ {t('session.useNote')}</button></div>
              ))}
            </div>
          </div>
        )}

        <div className="my-6 border-t border-line" />

        {generated && (
          <div className="mb-5 rounded-inner bg-violet-soft px-4 py-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="text-[13px] font-semibold text-violet">{t('session.generatedBy')}: {t(`session.source_${session.protocol_source || 'heuristic'}`)}</div>
              <Button size="sm" data-print-hide onClick={() => form.update({ protocol: Object.fromEntries(sectionKeys.map((k) => [k, generated[k] ?? ''])) })}>{t('session.applyGenerated')}</Button>
            </div>
            <div className="mt-2 grid gap-1 text-[14px] text-text-2">{sectionKeys.filter((k) => generated[k]).map((k) => <div key={k}><span className="font-semibold text-text">{t(`section.${k}`)}: </span><span className="whitespace-pre-wrap">{generated[k]}</span></div>)}</div>
          </div>
        )}

        <div className="flex flex-wrap items-baseline justify-between gap-2">
          <h2 className="m-0 font-display text-[18px] font-bold">{t('session.note')}</h2>
          <span className="text-[13px] text-text-3">{t('session.template')}: {t(`template.${v.template}`)}</span>
        </div>
        <div className="mt-2 divide-y divide-line">
          {sectionKeys.map((k) => (
            <div key={k} className="py-3">
              <div className="mb-0.5 text-[13px] font-semibold text-text-2">{t(`section.${k}`)}</div>
              <GrowingTextarea minRows={k === 'homework_draft' ? 1 : 2} value={v.protocol[k] ?? ''} aria-label={t(`section.${k}`)} onChange={(e) => form.update({ protocol: { ...v.protocol, [k]: e.target.value } })} />
            </div>
          ))}
        </div>
        <div className="mt-2 flex flex-wrap items-center gap-3 border-t border-line pt-4">
          <span className="text-[13px] font-semibold text-text-2">{t('session.risk')}:</span>
          <Segmented label={t('client.risk')} value={v.risk_level as (typeof RISKS)[number]} onChange={(r) => form.update({ risk_level: r })} options={RISKS.map((r) => ({ value: r, label: t(`risk.${r || 'none'}`) }))} />
          {v.risk_level && <input value={v.risk_note} onChange={(e) => form.update({ risk_note: e.target.value })} placeholder={t('session.riskNote')} aria-label={t('session.riskNote')}
            className="min-w-[200px] flex-1 rounded-full bg-panel-2 px-4 py-1.5 text-[14px] outline-none focus:ring-4 focus:ring-primary-soft" />}
        </div>
      </Card>

      {/* what grows out of the note */}
      <div className="grid items-start gap-5 md:grid-cols-2">
        <Card>
          <div className="px-5 pt-5 pb-2 font-display text-[16px] font-bold">{t('session.goalsProgress')}</div>
          {activeGoals.length ? <GoalList goals={activeGoals} clientId={clientId} sessionId={session.id} /> : <EmptyState title={t('goal.none')} className="py-6" />}
        </Card>
        <Card>
          <div className="flex items-center justify-between gap-2 px-5 pt-5 pb-2"><div className="font-display text-[16px] font-bold">{t('hw.title')}</div><Button size="sm" data-print-hide onClick={() => fromDraft.mutate()} loading={fromDraft.isPending}><ClipboardList size={14} />{t('hw.fromDraft')}</Button></div>
          <HomeworkList items={sessionHw} clientId={clientId} />
        </Card>
      </div>
      <div className="flex items-center justify-between px-1 text-[13px] text-text-3">
        <span>{session.paid_at ? `${t('home.paid')}: ${fmtMoney(session.paid_amount ?? session.fee, client.currency, lang)}` : ''}</span>
        <button type="button" className="inline-flex items-center gap-1 font-semibold text-text-3 hover:text-danger" onClick={() => setConfirmDelete(true)}><Trash2 size={13} />{t('session.delete')}</button>
      </div>
      {/* which session: the delete for a *file* names the file, and this one named nothing at all */}
      <Dialog open={confirmDelete} onOpenChange={setConfirmDelete} title={t('session.deleteTitle')}
        description={`${client.name} · ${fmtDate(v.held_on, lang, 'd MMMM yyyy')}`}>
        <div className="flex justify-end gap-2"><Button onClick={() => setConfirmDelete(false)}>{t('common.cancel')}</Button><Button variant="danger" onClick={() => remove.mutate()}>{t('common.delete')}</Button></div>
      </Dialog>
    </div>
  );
}
