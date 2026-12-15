// The home hero: the next appointment and the preparation for it. One centre of gravity on the screen —
// a large time, a live countdown, the person's face, a single button. Everything else is subordinate.
import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import { toast } from 'sonner';
import { AlertTriangle, ArrowRight, ClipboardList, Play, Sparkles } from 'lucide-react';
import { api } from '@/lib/api';
import { useT, reasonParts } from '@/lib/i18n';
import { fmtDate, fmtRelativeDay, fmtTime } from '@/lib/format';
import { until } from '@/lib/when';
import { latestPerInstrument, measureLabel } from '@/lib/measures';
import type { ClientPrepData, NextAppointment } from '@/lib/types';
import { Avatar } from '@/components/ui/Avatar';
import { Button } from '@/components/ui/Button';
import { Chip } from '@/components/ui/Card';

function useNow(everyMs = 60_000) {
  const [now, setNow] = useState(() => new Date());
  useEffect(() => { const id = window.setInterval(() => setNow(new Date()), everyMs); return () => window.clearInterval(id); }, [everyMs]);
  return now;
}

function Column({ title, children, limit = 3, card = false, icon }:
  { title: string; children: React.ReactNode[]; limit?: number; card?: boolean; icon?: React.ReactNode }) {
  const rows = children.filter(Boolean);
  if (!rows.length) return null;
  return (
    <div className={card ? 'min-w-0 rounded-[14px] bg-panel-2 p-4' : 'min-w-0'}>
      <div className="mb-2 flex items-center gap-2 text-[13px] font-semibold text-text-2">{card && icon}{title}</div>
      <ul className="m-0 flex list-none flex-col gap-2 p-0 text-[14px] leading-snug">{rows.slice(0, limit).map((r, i) => <li key={i} className={card ? '' : 'line-clamp-2'}>{r}</li>)}</ul>
    </div>
  );
}

/** Three preparation columns: what is concerning · since the last session · before the session. Empty ones are not rendered. */
export function PrepColumns({ prep, stacked = false, cards = false }: { prep: ClientPrepData; stacked?: boolean; cards?: boolean }) {
  const { t, lang } = useT();
  const since = prep.since_last_session, before = prep.before_session;
  const journal = since.journal.filter((j) => j.text.trim());
  return (
    <div className={stacked ? (cards ? 'grid gap-3' : 'grid gap-6') : 'grid gap-5 sm:grid-cols-3'}>
      <Column title={t('prep.attention')} limit={stacked ? 8 : 3} card={cards} icon={<AlertTriangle size={15} className="text-danger" />}>
        {prep.reasons.map((r, i) => {
          const { label, detail } = reasonParts(t, r.code, r.detail);
          const shown = /^\d{4}-\d{2}-\d{2}$/.test(detail) ? fmtDate(detail, lang) : detail;
          return <span key={i}><span className="font-semibold text-danger">{label}</span>{shown ? <span className="text-text-2"> · {shown}</span> : null}{stacked && r.hint ? <span className="text-text-3"> — {t(r.hint)}</span> : null}</span>;
        })}
      </Column>
      <Column title={t('prep.since')} limit={stacked ? 8 : 3} card={cards} icon={<Sparkles size={15} className="text-primary" />}>
        {since.checkins.count > 0 ? <span className="text-text-2">{t('prep.checkins', { count: since.checkins.count, avg: since.checkins.avg })}</span> : null}
        {...since.homework.map((h) => <span key={h.id}>{h.text}{h.reflection ? <span className="text-text-3"> — «{h.reflection}»</span> : null}</span>)}
        {...journal.map((j) => <span key={j.id} className="text-text-2">{j.text}</span>)}
      </Column>
      <Column title={t('prep.before')} limit={stacked ? 8 : 3} card={cards} icon={<ClipboardList size={15} className="text-text-2" />}>
        {before.last_plan ? <span><span className="text-text-3">{t('prep.lastPlan')}: </span>{before.last_plan.text}</span> : null}
        {/* one row per task, each on its own line: five task bodies joined by «, » was a paragraph
            that ended in «., » wherever one task met the next */}
        {before.homework_overdue.length
          ? (
            <span className="grid gap-0.5 text-warning">
              <span className="font-semibold">{t('prep.overdue')}</span>
              {before.homework_overdue.slice(0, 2).map((h) => <span key={h.id} className="block truncate">· {h.text}</span>)}
              {before.homework_overdue.length > 2
                && <span className="text-text-3">{t('common.andMore', { count: before.homework_overdue.length - 2 })}</span>}
            </span>
          )
          : null}
        {...before.memos.map((m) => <span key={m.id} className="text-text-2">{m.text}</span>)}
        {before.measures.length ? <span className="flex flex-wrap gap-1.5">{latestPerInstrument(before.measures).map((m, i) => <Chip key={i} tone={m.band === 'severe' || m.band === 'moderately_severe' || m.band === 'high' ? 'danger' : 'neutral'}>{measureLabel(t, m)}</Chip>)}</span> : null}
      </Column>
    </div>
  );
}

export function Hero({ next, endsAt, emptyDay }: { next: NextAppointment | null; endsAt: string | null; emptyDay: boolean }) {
  const { t, lang } = useT();
  const nav = useNavigate();
  const now = useNow();
  const start = useMutation({
    mutationFn: (id: number) => api.appointmentToSession(id),
    onSuccess: (r) => next && nav(`/clients/${next.client_id}/sessions/${r.session_id}`),
    onError: (e) => toast.error((e as Error).message),
  });

  if (!next) {
    return (
      <section className="surface px-6 py-7 md:px-8" style={{ background: 'var(--hero-grad)' }}>
        <div className="font-display text-[26px] font-extrabold leading-tight">{emptyDay ? t('home.free') : t('home.allDone')}</div>
        <div className="mt-1 text-text-2">{t('home.calendarHint')}</div>
      </section>
    );
  }

  const u = until(next.starts_at, endsAt, now);
  const when = u.kind === 'now' ? t('home.until.now')
    : u.kind === 'minutes' ? t('home.until.minutes', { count: u.m })
    : u.kind === 'hours' ? t('home.until.hours', { h: u.h, m: u.m })
    : u.kind === 'later' ? `${fmtRelativeDay(next.starts_at, lang, t)}` : '';
  const name = next.prep?.name ?? '';

  return (
    <section className="surface slide-up px-6 py-6 md:px-8 md:py-7" style={{ background: 'var(--hero-grad)' }}>
      <div className="flex flex-wrap items-start justify-between gap-6">
        <div className="flex min-w-0 flex-col gap-4 sm:flex-row sm:items-center sm:gap-6">
          <div>
            <div className="text-[13px] font-semibold text-text-2">{t('home.next')}</div>
            <div className="font-display text-[44px] font-extrabold leading-none tracking-tight tabular-nums">{fmtTime(next.starts_at, lang)}</div>
            <div className={u.kind === 'now' ? 'mt-1 font-semibold text-primary' : 'mt-1 text-text-2'}>{when}</div>
          </div>
          <div className="flex items-center gap-3">
            <Avatar name={name} size="xl" />
            <div className="min-w-0">
              <Link to={`/clients/${next.client_id}`} className="font-display text-[20px] font-bold leading-tight hover:text-primary">{name}</Link>
              <div className="text-[14px] text-text-2">{next.kind ? t(`cal.kind.${next.kind}`) : ''}{next.kind && next.note_status !== 'none' ? ' · ' : ''}{next.note_status !== 'none' ? `${t('home.note')}: ${t(`home.note.${next.note_status}`)}` : ''}</div>
            </div>
          </div>
        </div>
        {next.session_id
          ? <Button variant="primary" size="lg" className="shadow-[var(--shadow-cta)]" onClick={() => nav(`/clients/${next.client_id}/sessions/${next.session_id}`)}>{t('today.openSession')}<ArrowRight size={18} /></Button>
          : <Button variant="primary" size="lg" className="shadow-[var(--shadow-cta)]" onClick={() => start.mutate(next.appointment_id)} loading={start.isPending}><Play size={18} />{t('today.startSession')}</Button>}
      </div>
      {next.prep && (
        <div className="mt-6 border-t border-[color:rgba(9,39,50,.08)] pt-5">
          <PrepColumns prep={next.prep} />
          <Link to={`/clients/${next.client_id}`} className="mt-4 inline-flex items-center gap-1 text-[14px] font-semibold text-primary hover:underline">{t('home.fullCard')}<ArrowRight size={14} /></Link>
        </div>
      )}
    </section>
  );
}
