// Sessions as an agenda: a date block (big day number, month underneath), one line of the plan,
// and chips only where there is something to say. Grouped by month, as in Google Calendar.
import { Link } from 'react-router-dom';
import { Plus } from 'lucide-react';
import { useT } from '@/lib/i18n';
import { fmtDate } from '@/lib/format';
import type { Session } from '@/lib/types';
import { Button } from '@/components/ui/Button';
import { Card, Chip, EmptyState } from '@/components/ui/Card';
import { riskTone } from '../Clients';

export function SessionsTab({ clientId, sessions, onNew }: { clientId: number; sessions: Session[]; onNew: () => void }) {
  const { t, lang } = useT();
  if (!sessions.length) return <Card><EmptyState title={t('session.none')} action={<Button variant="primary" onClick={onNew}><Plus size={16} />{t('session.new')}</Button>} /></Card>;
  const groups = new Map<string, Session[]>();
  sessions.forEach((s) => { const k = fmtDate(s.held_on, lang, 'LLLL yyyy'); groups.set(k, [...(groups.get(k) ?? []), s]); });
  const total = sessions.length;
  let index = total;
  return (
    <div className="grid gap-5 [&>*]:min-w-0">
      {[...groups.entries()].map(([month, list]) => (
        <div key={month}>
          <div className="mb-2 px-1 font-display text-[15px] font-bold capitalize text-text-2">{month}</div>
          <Card className="divide-y divide-line">
            {list.map((s) => {
              const n = index--;
              const planKey = (s.template ?? 'protocol') === 'protocol' ? 'next_steps' : 'plan';
              const plan = s.protocol?.[planKey]?.trim();
              const preview = (s.has_note ? (s.protocol && Object.values(s.protocol).find(Boolean)) || s.raw_notes : '') || '';
              return (
                <Link key={s.id} to={`/clients/${clientId}/sessions/${s.id}`} className="group flex items-center gap-4 px-5 py-3.5 transition-colors hover:bg-panel-2">
                  <div className="w-11 flex-none text-center">
                    <div className="font-display text-[22px] font-extrabold leading-none tabular-nums">{fmtDate(s.held_on, lang, 'd')}</div>
                    <div className="text-[11px] font-semibold uppercase text-text-3">{fmtDate(s.held_on, lang, 'EEE')}</div>
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
                      <span className="font-semibold">{t('session.ordinal', { n })}</span>
                      {s.duration_min ? <span className="text-[13px] text-text-3">{s.duration_min} {t('common.min')}</span> : null}
                      {!s.has_note && <Chip tone="warn">{t('home.note')}: {t('home.note.empty')}</Chip>}
                      {s.risk_level && s.risk_level !== 'low' && <Chip tone={riskTone(s.risk_level)}>{t('client.risk')}: {t(`risk.${s.risk_level}`)}</Chip>}
                      {s.fee !== null && !s.paid_at && <Chip tone="warn">{t('home.paid')}: {t('common.no')}</Chip>}
                    </div>
                    {plan
                      ? <div className="mt-0.5 truncate text-[14px] text-text-2"><span className="text-text-3">{t('prep.lastPlan')}: </span>{plan}</div>
                      : preview ? <div className="mt-0.5 truncate text-[14px] text-text-2">{preview.split('\n')[0]}</div> : null}
                  </div>
                  <span className="text-text-3 transition-transform group-hover:translate-x-0.5">→</span>
                </Link>
              );
            })}
          </Card>
        </div>
      ))}
    </div>
  );
}
