// Overview: prep and the timeline on the left, the numbers on the right. The timeline is a line with
// dots coloured by type and pill filters instead of a "Show all" toggle (research 5).
import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { clsx } from 'clsx';
import { format } from 'date-fns';
import { AlertTriangle, ArrowRight, Minus, TrendingDown, TrendingUp } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtDate, fmtRelativeDay } from '@/lib/format';
import { dayInZone, dayStart } from '@/lib/tz';
import { goalTrend } from '@/lib/goals';
import type { Checkin, Client, Goal, Habit, Homework, JournalEntry, Measure, Note, SafetyPlan, Session } from '@/lib/types';
import { Card, CardHeader, Chip, EmptyState } from '@/components/ui/Card';
import { Bar } from '@/components/ui/Charts';
import { PrepColumns } from '@/components/home/Hero';
import { HabitStats, HabitTitle } from '@/components/domain/Habits';
import { bandTone } from '@/components/domain/Measures';
import { MeasureCard } from './MeasuresTab';
import { MoodBars } from './MoodBars';
import { riskTone } from '../Clients';

type Event = { at: string; type: string; title: string; sub?: string; to?: string; tone: 'ok' | 'warn' | 'danger' | 'neutral' | 'active' | 'violet'; details?: { at: string; text: string }[] };
const DOT: Record<string, string> = { ok: 'bg-success', warn: 'bg-warning', danger: 'bg-danger', neutral: 'bg-text-3', active: 'bg-primary', violet: 'bg-violet' };
const FILTERS = ['all', 'session', 'homework', 'measure', 'journal', 'checkin'] as const;

/** The Monday of the week in the therapist's time zone — check-ins are grouped by calendar week. */
function weekKey(iso: string): string {
  const d = dayStart(dayInZone(new Date(iso)));
  d.setDate(d.getDate() - ((d.getDay() + 6) % 7));
  return format(d, 'yyyy-MM-dd');
}

export function OverviewTab({ clientId, client, sessions, homework, goals, measures, checkins, notes, habits, journal, safety }: {
  clientId: number; client: Client; sessions: Session[]; homework: Homework[]; goals: Goal[]; measures: Measure[];
  checkins: Checkin[]; notes: Note[]; habits: Habit[]; journal: JournalEntry[]; safety: SafetyPlan | undefined;
}) {
  const { t, lang } = useT();
  const [filter, setFilter] = useState<(typeof FILTERS)[number]>('all');
  const [openWeek, setOpenWeek] = useState('');
  const { data: prep } = useQuery({ queryKey: keys.prep(clientId), queryFn: () => api.prep(clientId) });
  const { data: settings } = useQuery({ queryKey: keys.settings, queryFn: api.settings });
  const delta = settings?.attention_score_delta ?? 5;
  const all = filter === 'all';

  const events = useMemo(() => {
    const ev: Event[] = [];
    sessions.forEach((s) => ev.push({ at: s.held_on, type: 'session', title: (s.protocol && Object.values(s.protocol).find(Boolean)) || s.raw_notes || t('session.noProtocol'), to: `/clients/${clientId}/sessions/${s.id}`, tone: 'active' }));
    // homework: the overview shows only what is done — that is what there is something to ask about; the "Homework" filter shows everything
    homework.filter((h) => !all || h.done_at).forEach((h) => ev.push({ at: h.done_at ?? h.created_at, type: 'homework', title: h.text, sub: h.done_at ? t(`hw.doneBy_${h.done_by || 'therapist'}`) + (h.reflection ? ` · «${h.reflection}»` : '') : t('hw.open'), tone: h.done_at ? 'ok' : 'neutral' }));
    journal.forEach((e) => ev.push({ at: e.at, type: 'journal', title: e.text || String(e.fields?.thought ?? e.fields?.situation ?? ''), sub: t(`journal.kind.${e.kind}`), tone: 'violet' }));
    const filled = measures.filter((m) => m.filled_at && m.score !== null);
    filled.forEach((m, i) => {
      const prev = filled.slice(i + 1).find((x) => x.instrument === m.instrument);
      const jump = prev ? Math.abs((m.score ?? 0) - (prev.score ?? 0)) : 0;
      // the overview shows only a notable change; the "Measures" filter shows every submission
      if (all && !(prev && jump >= delta)) return;
      ev.push({ at: m.filled_at!, type: 'measure', title: `${m.instrument.toUpperCase()} ${m.score} · ${t(`measure.band.${m.band}`)}`, sub: prev ? t('timeline.change', { from: prev.score ?? 0, to: m.score ?? 0 }) : undefined, tone: bandTone(m.band) });
    });
    if (!all) {
      notes.forEach((n) => ev.push({ at: n.captured_at, type: 'note', title: n.text, tone: 'neutral' }));
      checkins.forEach((c) => ev.push({ at: c.at, type: 'checkin', title: `${t(`mood.${c.mood}`)}${c.note ? ` — ${c.note}` : ''}`, tone: 'neutral' }));
    } else {
      // a check-in every day is noise; a week is one row that expands in place
      const byWeek = new Map<string, Checkin[]>();
      checkins.forEach((c) => { const k = weekKey(c.at); byWeek.set(k, [...(byWeek.get(k) ?? []), c]); });
      byWeek.forEach((list, week) => {
        const avg = Math.round((list.reduce((a, c) => a + c.mood, 0) / list.length) * 10) / 10;
        ev.push({ at: list[0].at, type: 'checkin', title: t('timeline.weekMood', { count: list.length, avg }), details: list.map((c) => ({ at: c.at, text: `${t(`mood.${c.mood}`)}${c.note ? ` — ${c.note}` : ''}` })), sub: week, tone: 'neutral' });
      });
    }
    return ev.filter((e) => all || e.type === filter).sort((a, b) => b.at.localeCompare(a.at)).slice(0, all ? 60 : 200);
  }, [sessions, notes, homework, measures, goals, checkins, journal, clientId, t, all, filter, delta]);

  const activeGoals = goals.filter((g) => g.status === 'active');
  const ownHabits = habits.filter((h) => !h.method_run_id);

  return (
    <div className="grid items-start gap-5 lg:grid-cols-[1.3fr_1fr]">
      <div className="grid content-start gap-5">
        {prep && (prep.reasons.length || prep.since_last_session.homework.length || prep.since_last_session.checkins.count || prep.before_session.last_plan || prep.before_session.memos.length || prep.before_session.measures.length) ? (
          <Card className="p-5">
            <div className="mb-3 font-display text-[16px] font-bold">{t('overview.prep')}</div>
            <PrepColumns prep={prep} stacked cards />
          </Card>
        ) : null}
        <Card>
          <CardHeader title={t('timeline.title')} />
          {/* wrapped, not scrolled sideways: at 390 this strip held 484px of filters in 364 with
              `no-scrollbar`, so «Щоденник» was clipped mid-word and «Настрій» was simply not there */}
          <div className="flex flex-wrap gap-1.5 px-5 pb-3">
            {FILTERS.map((f) => (
              <button key={f} type="button" onClick={() => setFilter(f)}
                className={clsx('flex-none whitespace-nowrap pill px-3 py-1 text-[13px] font-semibold transition-colors', filter === f ? 'bg-cta text-cta-ink' : 'bg-panel-2 text-text-2 hover:bg-panel-3')}>
                {t(`timeline.filter.${f}`)}
              </button>
            ))}
          </div>
          {events.length ? (
            <ol className="m-0 list-none px-5 pb-5">
              {events.map((e, i) => (
                <li key={i} className="relative grid grid-cols-[64px_1fr] gap-3 py-2 pl-5 before:absolute before:left-[7px] before:top-0 before:h-full before:w-px before:bg-line">
                  <span className={clsx('absolute left-[4px] top-[15px] h-[7px] w-[7px] rounded-full ring-2 ring-panel', DOT[e.tone])} />
                  <div className="pt-0.5 text-[12px] text-text-3">{fmtRelativeDay(e.at, lang, t)}</div>
                  <div className="min-w-0">
                    <div className="flex min-w-0 items-baseline gap-2">
                      <span className="flex-none text-[12px] font-semibold text-text-3">{t(`timeline.${e.type}`)}</span>
                      {e.to
                        ? <Link to={e.to} className="min-w-0 truncate text-[14px] font-medium hover:text-primary">{e.title}</Link>
                        : e.details
                          ? <button type="button" onClick={() => setOpenWeek(openWeek === e.sub ? '' : e.sub ?? '')} className="min-w-0 truncate text-left text-[14px] hover:text-primary">{e.title}</button>
                          : <span className="min-w-0 truncate text-[14px]">{e.title}</span>}
                    </div>
                    {e.sub && !e.details && <div className="text-[12px] text-text-3">{e.sub}</div>}
                    {e.details && openWeek === e.sub && (
                      <ul className="mt-1 grid gap-0.5 text-[13px] text-text-2">{e.details.map((d, j) => <li key={j}><span className="text-text-3">{fmtDate(d.at, lang)} · </span>{d.text}</li>)}</ul>
                    )}
                  </div>
                </li>
              ))}
            </ol>
          ) : <EmptyState title={t('timeline.empty')} />}
        </Card>
      </div>

      <div className="grid content-start gap-5">
        <Card>
          <CardHeader title={t('goal.title')} sub={activeGoals.length ? String(activeGoals.length) : undefined} />
          {activeGoals.length ? (
            <div className="grid gap-3 px-5 pb-5 [&>*]:min-w-0">
              {activeGoals.map((g) => {
                const dir = goalTrend(g.updates);
                return (
                  <div key={g.id}>
                    <div className="flex items-center gap-2 text-[14px]">
                      <span className="min-w-0 flex-1 truncate font-medium">{g.title}</span>
                      {dir === 'up' && <TrendingUp size={14} className="text-success" />}{dir === 'down' && <TrendingDown size={14} className="text-warning" />}{dir === 'flat' && <Minus size={14} className="text-text-3" />}
                      <span className="font-display text-[15px] font-bold tabular-nums">{g.last_score ?? '—'}<span className="text-[12px] font-medium text-text-3">/10</span></span>
                    </div>
                    <Bar value={g.last_score ?? 0} max={10} className="mt-1.5" />
                  </div>
                );
              })}
            </div>
          ) : <EmptyState title={t('goal.none')} className="py-6" />}
        </Card>

        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-1 xl:grid-cols-2">
          {['phq9', 'gad7'].map((code) => <MeasureCard key={code} code={code} measures={measures} compact />)}
        </div>

        <Card>
          <CardHeader title={t('checkin.title')} sub={t('checkin.last30')} />
          <div className="px-5 pb-5"><MoodBars checkins={checkins} /></div>
        </Card>

        {/* a habit a method prescribes lives on that method's screen and nowhere else — the portal has
            always filtered these out, the client card never did (CLAUDE.md) */}
        {ownHabits.length > 0 && (
          <Card>
            <CardHeader title={t('habit.title')} sub={String(ownHabits.length)} />
            <div className="grid gap-3 px-5 pb-5 [&>*]:min-w-0">{ownHabits.map((h) => <div key={h.id} className="grid gap-1"><HabitTitle habit={h} /><HabitStats habit={h} /></div>)}</div>
          </Card>
        )}

        <Card className="px-5 py-4">
          <div className="flex flex-wrap items-center gap-2">
            {client.risk_level
              ? <Chip tone={riskTone(client.risk_level)}><AlertTriangle size={11} />{t('client.risk')}: {t(`risk.${client.risk_level}`)}</Chip>
              : <Chip>{t('client.risk')}: {t('risk.none')}</Chip>}
            <Chip tone={safety?.filled ? 'ok' : client.risk_level === 'high' ? 'danger' : 'neutral'}>{t('tab.safety')}: {safety?.filled ? t('safety.filledShort') : t('safety.missingShort')}</Chip>
            <Link to={`/clients/${clientId}?tab=safety`} className="ml-auto inline-flex items-center gap-1 text-[13px] font-semibold text-primary hover:underline">{t('overview.openSafety')}<ArrowRight size={13} /></Link>
          </div>
        </Card>
      </div>
    </div>
  );
}
