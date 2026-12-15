// Mood over 30 days as bars: a day with no check-in is a quiet tick, so that the silence is visible.
import { addDays, format } from 'date-fns';
import { useT } from '@/lib/i18n';
import { fmtDate } from '@/lib/format';
import { dayInZone, dayStart } from '@/lib/tz';
import type { Checkin } from '@/lib/types';
import { DayBars } from '@/components/ui/Charts';
import { EmptyState } from '@/components/ui/Card';

export function MoodBars({ checkins, days = 30 }: { checkins: Checkin[]; days?: number }) {
  const { t, lang } = useT();
  if (!checkins.length) return <EmptyState title={t('checkin.none')} className="py-4" />;
  const byDay = new Map<string, Checkin>();
  checkins.forEach((c) => byDay.set(format(dayStart(dayInZone(new Date(c.at))), 'yyyy-MM-dd'), c));
  const today = dayStart(dayInZone(new Date()));
  const rows = Array.from({ length: days }, (_, i) => {
    const d = addDays(today, i - days + 1), key = format(d, 'yyyy-MM-dd'), c = byDay.get(key);
    return { key, value: c ? c.mood : null, label: c ? `${fmtDate(c.at, lang)}: ${t(`mood.${c.mood}`)}${c.note ? ` — ${c.note}` : ''}` : fmtDate(d.toISOString(), lang),
      tone: c ? (c.mood <= 2 ? 'danger' as const : c.mood === 3 ? 'warning' as const : 'success' as const) : undefined };
  });
  const filled = rows.filter((r) => r.value !== null);
  const avg = filled.length ? Math.round((filled.reduce((a, r) => a + (r.value ?? 0), 0) / filled.length) * 10) / 10 : null;
  const last = [...checkins].sort((a, b) => b.at.localeCompare(a.at))[0];
  return (
    <div>
      <div className="mb-2 flex items-baseline gap-2">
        <span className="font-display text-[24px] font-extrabold leading-none">{last ? t(`mood.${last.mood}`) : '—'}</span>
        {avg !== null && <span className="text-[13px] text-text-3">{t('checkin.avg', { avg })} · {t('checkin.days', { count: filled.length })}</span>}
      </div>
      <DayBars days={rows} />
      <div className="mt-1 flex justify-between text-[11px] text-text-3"><span>{fmtDate(addDays(today, 1 - days).toISOString(), lang)}</span><span>{t('common.today')}</span></div>
      {last?.note && <div className="mt-2 text-[13px] text-text-2"><span className="text-text-3">{fmtDate(last.at, lang)} · </span>{last.note}</div>}
    </div>
  );
}
