// Preparation for an appointment with a client: three layers, from the worrying to the routine.
// The same block appears in the feed and under "next session" — the therapist learns to read it once.
// Empty subsections are not rendered: an empty block says nothing and only takes up screen space.
import { Link } from 'react-router-dom';
import { AlertTriangle, ExternalLink, Mail } from 'lucide-react';
import type { ClientPrepData } from '@/lib/types';
import { useT, reasonParts } from '@/lib/i18n';
import { fmtDate, fmtRelativeDay } from '@/lib/format';
import { latestPerInstrument, measureLabel } from '@/lib/measures';
import { Chip } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section>
      <h4 className="mb-2 font-display text-[13px] font-semibold text-text-2">{title}</h4>
      {children}
    </section>
  );
}

export function ClientPrep({ data, email, actions = true }: { data: ClientPrepData; email?: string; actions?: boolean }) {
  const { t, lang } = useT();
  const since = data.since_last_session;
  const before = data.before_session;

  const journal = since.journal.filter((j) => j.text.trim());
  const hasSince = since.homework.length > 0 || journal.length > 0 || since.checkins.count > 0;
  const hasBefore = !!before.last_plan || before.memos.length > 0 || before.measures.length > 0
    || before.homework_overdue.length > 0;

  return (
    <div className="flex flex-col gap-4">
      {data.reasons.length > 0 && (
        <Section title={t('prep.attention')}>
          <ul className="flex flex-col gap-1.5">
            {data.reasons.map((r, i) => {
              const { label, detail } = reasonParts(t, r.code, r.detail);
              // a date in the detail is shown in human form, everything else exactly as the source sent it
              const shown = /^\d{4}-\d{2}-\d{2}$/.test(detail) ? fmtDate(detail, lang) : detail;
              return (
                <li key={i} className="flex items-start gap-2 text-sm">
                  <AlertTriangle size={15} className="mt-0.5 shrink-0 text-warning" />
                  <span>
                    <span className="font-medium">{label}</span>
                    {shown ? <span className="text-text-3"> · {shown}</span> : null}
                    {r.hint ? <span className="text-text-3"> — {t(r.hint)}</span> : null}
                  </span>
                </li>
              );
            })}
          </ul>
        </Section>
      )}

      {hasSince && (
        <Section title={t('prep.since')}>
          <div className="flex flex-col gap-2 text-sm">
            {since.checkins.count > 0 && (
              <div className="text-text-2">
                {t('prep.checkins', { count: since.checkins.count, avg: since.checkins.avg })}
                {since.habits_rate > 0 ? ` · ${t('prep.habits', { rate: since.habits_rate })}` : ''}
              </div>
            )}
            {since.homework.map((h) => (
              <div key={h.id}>
                <div className="font-medium">{h.text}</div>
                {h.reflection && <div className="text-text-3">«{h.reflection}»</div>}
              </div>
            ))}
            {journal.map((j) => (
              <div key={j.id} className="text-text-2">
                <span className="text-text-3">{fmtRelativeDay(j.at, lang, t)} · </span>{j.text}
              </div>
            ))}
          </div>
        </Section>
      )}

      {hasBefore && (
        <Section title={t('prep.before')}>
          <div className="flex flex-col gap-2 text-sm">
            {before.last_plan && (
              <div>
                <div className="text-text-3">{t('prep.lastPlan')} · {fmtDate(before.last_plan.held_on, lang)}</div>
                <div>{before.last_plan.text}</div>
              </div>
            )}
            {before.homework_overdue.length > 0 && (
              <div className="grid gap-0.5 text-warning">
                <span className="font-semibold">{t('prep.overdue')}</span>
                {before.homework_overdue.slice(0, 3).map((h) => (
                  <span key={h.id} className="block truncate">· {h.text}</span>
                ))}
                {before.homework_overdue.length > 3
                  && <span className="text-text-3">{t('common.andMore', { count: before.homework_overdue.length - 3 })}</span>}
              </div>
            )}
            {before.memos.map((m) => (
              <div key={m.id} className="text-text-2">· {m.text}</div>
            ))}
            {before.measures.length > 0 && (
              <div className="flex flex-wrap gap-1.5">
                {latestPerInstrument(before.measures).map((m, i) => (
                  <Chip key={i} tone={m.band === 'severe' || m.band === 'moderately_severe' || m.band === 'high' ? 'danger' : 'neutral'}>
                    {measureLabel(t, m)}
                  </Chip>
                ))}
              </div>
            )}
          </div>
        </Section>
      )}

      {!data.reasons.length && !hasSince && !hasBefore && (
        <div className="text-sm text-text-3">{t('prep.quiet')}</div>
      )}

      {actions && (
        <div className="flex flex-wrap gap-2">
          <Link to={`/clients/${data.client_id}`}>
            <Button size="sm"><ExternalLink size={14} />{t('prep.openCard')}</Button>
          </Link>
          {email && (
            <a href={`mailto:${email}`}>
              <Button size="sm" variant="secondary"><Mail size={14} />{t('prep.write')}</Button>
            </a>
          )}
        </div>
      )}
    </div>
  );
}
