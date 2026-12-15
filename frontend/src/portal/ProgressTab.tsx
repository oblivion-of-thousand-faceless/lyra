// "Динаміка" — the analytical half of the client's own record.
//
// What it used to be: a gradient hero with a flame and a streak count, four equal-weight figures, a raw
// 1–5 line chart with no reference, a 63-cell grid stretched across the full width, and the habits.
// Taras: the flame is the wrong hero, the chart says nothing, the grid is stretched and meaningless.
//
// What it is now, in the order the evidence puts it:
//   1. one sentence comparing the person to their *own* previous two months (Oura's balance model),
//      and nothing else at that size;
//   2. one chart, 180px, with a rolling mean, the spread of a day, and the person's own baseline;
//   3. context on the same axis — what was done, as ticks on the baseline;
//   4. what moves it: tags ranked by the mood when they are present against when they are not;
//   5. the questionnaire trajectory, the measure that actually belongs here (Fortney 2017);
//   6. a 28-day strip coloured by that day's mood — not stretched, and not a streak.
import { useMemo, useState } from 'react';
import { clsx } from 'clsx';
import { useT } from '../lib/i18n';
import { fmtDate } from '../lib/format';
import { dayInZone } from '../lib/tz';
import { Card, CardHeader } from '../components/ui/Card';
import { TrendChart } from '../components/ui/Charts';
import { tagLabel } from '../components/domain/Journal';
import { measureLabel } from '../lib/measures';
import { MoodChart, NEED_BASELINE, type Day } from './MoodChart';
import { usePortal } from './api';

const RANGES = [7, 30, 60] as const;
/** How far a 14-day average has to move before we call it a change rather than weather. */
const SMALL = 0.25, BIG = 0.75;

export function ProgressTab() {
  const { t } = useT();
  const { data, today } = usePortal();
  const [range, setRange] = useState<number>(30);

  const byDay = useMemo(() => group(data.checkins), [data.checkins]);
  const shown = useMemo(() => byDay.filter((d) => daysAgo(d.day, today) < range), [byDay, today, range]);
  const marks = useMemo(() => {
    const set = new Set<string>();
    data.homework.forEach((h) => { if (h.done_at) set.add(dayInZone(new Date(h.done_at))); });
    return [...set].filter((d) => shown.length > 0 && d >= shown[0].day && d <= shown[shown.length - 1].day);
  }, [data.homework, shown]);

  // the baseline is the person's own: every day we know about, never the ceiling of the scale
  const baseline = byDay.length >= NEED_BASELINE ? avg(byDay.map((d) => d.mean)) : null;
  const last14 = byDay.filter((d) => daysAgo(d.day, today) < 14);
  const earlier = byDay.filter((d) => daysAgo(d.day, today) >= 14);

  return (
    <div className="stack">
      <Hero byDay={byDay} last14={last14} earlier={earlier} />

      {shown.length > 1 ? (
        <section>
          <div className="mb-1 flex items-center justify-between gap-2 px-1">
            <h2 className="m-0 font-display text-[15px] font-bold">{t('progress.moodChart')}</h2>
            <div className="flex gap-1">
              {RANGES.map((r) => (
                <button key={r} type="button" onClick={() => setRange(r)} aria-pressed={range === r}
                  className={clsx('h-7 pill px-2.5 text-[12px] font-semibold tabular-nums transition-colors',
                    range === r ? 'bg-cta text-cta-ink' : 'text-text-3 hover:bg-panel-2')}>
                  {r}
                </button>
              ))}
            </div>
          </div>
          <MoodChart days={shown} baseline={baseline} marks={marks} />
        </section>
      ) : (
        <div className="px-1 text-[14px] text-text-3">{t('progress.noChart')}</div>
      )}

      <div className="grid items-start gap-4 sm:grid-cols-2">
        <div className="stack">
          <Spread />
          <Influences />
          <ByWeekday />
        </div>
        <div className="stack">
          <Presence />
          <Weekly />
          <Measures />
        </div>
      </div>

    </div>
  );
}

/** The one large thing on the screen: a sentence, and only the compared phrase carries colour. */
function Hero({ byDay, last14, earlier }: { byDay: Day[]; last14: Day[]; earlier: Day[] }) {
  const { t } = useT();
  const records = byDay.reduce((a, d) => a + d.n, 0);
  if (!byDay.length) {
    return <h1 className="m-0 px-1 font-display text-[22px] font-extrabold leading-tight">{t('progress.hero.none')}</h1>;
  }
  const word = (v: number) => t(`mood.${Math.min(5, Math.max(1, Math.round(v)))}`);
  // the plural form follows `days`, so the count of records travels under a name `pickForm` does not
  // read: with `count` it chose the form for the wrong number («12 днів» for two days of records)
  const sub = t('progress.hero.sub', { days: byDay.length, records });

  if (byDay.length < NEED_BASELINE || !earlier.length) {
    return (
      <header className="px-1">
        <h1 className="m-0 max-w-[24ch] font-display text-[26px] font-extrabold leading-[1.15] sm:text-[34px]">
          {t('progress.hero.early', { days: byDay.length, word: word(avg(byDay.map((d) => d.mean))) })}
        </h1>
        <p className="mb-0 mt-1.5 text-[13px] text-text-3">{sub}</p>
      </header>
    );
  }

  const now = avg(last14.map((d) => d.mean)), was = avg(earlier.map((d) => d.mean));
  const delta = now - was;
  const key = Math.abs(delta) < SMALL ? 'same'
    : delta > 0 ? (delta >= BIG ? 'upBig' : 'upSmall')
      : (delta <= -BIG ? 'downBig' : 'downSmall');
  const tone = key === 'same' ? 'text-text-2' : key.startsWith('up') ? 'text-success' : 'text-warning';

  return (
    <header className="px-1">
      <h1 className="m-0 max-w-[26ch] font-display text-[26px] font-extrabold leading-[1.15] sm:text-[34px]">
        {t('progress.hero.avg', { word: word(now) })} — <span className={tone}>{t(`progress.hero.${key}`)}</span>
      </h1>
      <p className="mb-0 mt-1.5 text-[13px] text-text-3">{sub}</p>
    </header>
  );
}

/** What moves it: each tag's average mood when it is present, against the days it is not. */
function Influences() {
  const { t } = useT();
  const { data } = usePortal();
  const rows = useMemo(() => {
    const all = data.checkins;
    if (all.length < 4) return [];
    const tags = new Set<string>();
    all.forEach((c) => c.tags.forEach((x) => tags.add(x)));
    const out: { tag: string; delta: number }[] = [];
    for (const tag of tags) {
      const withIt = all.filter((c) => c.tags.includes(tag));
      const without = all.filter((c) => !c.tags.includes(tag));
      // five is the point at which one bad evening stops deciding the answer; below it this is not a
      // finding about a person's life, it is a rounding error with a label on it
      if (withIt.length < 5 || without.length < 5) continue;
      const delta = avg(withIt.map((c) => c.mood)) - avg(without.map((c) => c.mood));
      if (Math.abs(delta) >= 0.3) out.push({ tag, delta });
    }
    return out.sort((a, b) => Math.abs(b.delta) - Math.abs(a.delta)).slice(0, 4);
  }, [data.checkins]);

  if (!rows.length) return null;
  const span = Math.max(0.5, ...rows.map((r) => Math.abs(r.delta)));
  return (
    <Card>
      <CardHeader title={t('progress.influences')} />
      <div className="grid gap-3 px-5 pb-5">
        {rows.map((r) => {
          const pct = (Math.abs(r.delta) / span) * 50;
          const up = r.delta > 0;
          return (
            <div key={r.tag} className="grid grid-cols-[1fr_auto] items-end gap-2">
              <div className="min-w-0">
                <div className="truncate text-[13px] font-semibold">{tagLabel(t, r.tag)}</div>
                {/* the sign is a shape, not only a colour: the bars diverge from the centre */}
                <div className="relative mt-1 h-2 pill bg-panel-2">
                  <span className="absolute inset-y-0 left-1/2 w-px bg-line-strong" />
                  <span className={clsx('absolute inset-y-0 pill', up ? 'bg-success' : 'bg-warning')}
                    style={up ? { left: '50%', width: `${pct}%` } : { right: '50%', width: `${pct}%` }} />
                </div>
              </div>
              <span className={clsx('flex-none font-display text-[13px] font-bold tabular-nums', up ? 'text-success' : 'text-warning')}>
                {up ? '+' : '−'}{Math.abs(r.delta).toFixed(1)}
              </span>
            </div>
          );
        })}
      </div>
    </Card>
  );
}

/**
 * Which days of the week are heavy. A single number for the month hides the thing most people already
 * half-know about themselves — that Mondays, or Sundays, are their own weather.
 */
function ByWeekday() {
  const { t } = useT();
  const { data } = usePortal();
  const rows = useMemo(() => {
    const by: number[][] = [[], [], [], [], [], [], []];
    data.checkins.forEach((c) => {
      // the weekday of the day the person was living in, not of the browser's: a Sunday evening
      // check-in in one zone is a Monday in another, and the column it fell in was the wrong one
      const d = new Date(`${dayInZone(new Date(c.at))}T12:00:00`);
      by[(d.getDay() + 6) % 7].push(c.mood);   // Monday first
    });
    return by.map((xs) => (xs.length ? avg(xs) : null));
  }, [data.checkins]);
  if (rows.every((r) => r === null) || data.checkins.length < 7) return null;
  const known = rows.filter((r): r is number => r !== null);
  const lo = Math.min(...known), hi = Math.max(...known);

  return (
    <Card className="pad">
      <h2 className="m-0 font-display text-[15px] font-bold">{t('progress.byWeekday')}</h2>
      {/* `items-end` on the row made every column shrink to its content, so the percentage heights
          inside resolved against nothing and the whole chart drew as a hairline */}
      <div role="img" aria-label={rows.map((v, i) => `${t(`weekday.short.${i}`)}: ${v === null ? '—' : t(`mood.${Math.round(v)}`)}`).join(', ')}
        className="mt-3 flex items-stretch gap-1.5" style={{ height: 96 }}>
        {rows.map((v, i) => (
          <div key={i} className="flex min-w-0 flex-1 flex-col justify-end gap-1.5">
            <div className="w-full rounded-mark transition-[height]"
              title={v === null ? undefined : t(`mood.${Math.round(v)}`)}
              style={{
                height: v === null ? 3 : `${18 + ((v - 1) / 4) * 72}%`,
                background: v === null ? 'var(--panel-3)'
                  : hi > lo && v >= hi - 0.01 ? 'var(--success)'
                    : hi > lo && v <= lo + 0.01 ? 'var(--warning)' : 'var(--primary)',
              }} />
            <span className="text-center text-[11px] text-text-3">{t(`weekday.short.${i}`)}</span>
          </div>
        ))}
      </div>
      {hi - lo >= 0.5 && (
        <p className="mb-0 mt-2.5 text-[13px] text-text-2">
          {t('progress.weekdaySays', {
            best: t(`weekday.${(rows.indexOf(hi) + 1) % 7}`),
            worst: t(`weekday.${(rows.indexOf(lo) + 1) % 7}`),
          })}
        </p>
      )}
    </Card>
  );
}

/**
 * How the days fell across the five words. It needs no fortnight and no baseline — five days are
 * enough for a shape — and it answers the question the line chart cannot: not «where am I now» but
 * «how often is it like this». The words are the axis; the number beside each one is the count.
 */
function Spread() {
  const { t } = useT();
  const { data } = usePortal();
  const byDay = useMemo(() => group(data.checkins), [data.checkins]);
  if (byDay.length < 5) return null;
  const counts = [5, 4, 3, 2, 1].map((v) => ({ v, n: byDay.filter((d) => Math.round(d.mean) === v).length }));
  const top = Math.max(1, ...counts.map((c) => c.n));
  const tone = (v: number) => (v >= 4 ? 'var(--success)' : v === 3 ? 'var(--primary)' : 'var(--warning)');

  return (
    <Card className="pad">
      <div className="flex items-baseline justify-between gap-2">
        <h2 className="m-0 font-display text-[15px] font-bold">{t('progress.spread')}</h2>
        <span className="text-[13px] tabular-nums text-text-3">{t('progress.spreadOf', { count: byDay.length })}</span>
      </div>
      <div className="mt-3 grid gap-1.5">
        {counts.map((c) => (
          <div key={c.v} className="grid grid-cols-[88px_1fr_auto] items-center gap-2">
            <span className="truncate text-[13px] text-text-2">{t(`mood.${c.v}`)}</span>
            <span className="h-2.5 min-w-0 pill bg-panel-2">
              <span data-ink className="block h-full pill" style={{ width: `${(c.n / top) * 100}%`, background: tone(c.v) }} />
            </span>
            <span className="w-5 text-right text-[12px] tabular-nums text-text-3">{c.n || ''}</span>
          </div>
        ))}
      </div>
    </Card>
  );
}

/** What was actually done, week by week: entries written and tasks finished. Effort, not presence. */
function Weekly() {
  const { t } = useT();
  const { data, today } = usePortal();
  const weeks = useMemo(() => {
    const out: { key: string; entries: number; tasks: number }[] = [];
    const end = Date.parse(today);
    for (let w = 7; w >= 0; w--) {
      const from = end - (w * 7 + 6) * DAY, to = end - w * 7 * DAY;
      const inRange = (iso: string) => { const x = Date.parse(dayInZone(new Date(iso))); return x >= from && x <= to; };
      out.push({
        key: String(w),
        entries: data.journal.filter((e) => inRange(e.at)).length,
        tasks: data.homework.filter((h) => h.done_at && inRange(h.done_at)).length,
      });
    }
    return out;
  }, [data.journal, data.homework, today]);
  const top = Math.max(1, ...weeks.map((w) => w.entries + w.tasks));
  // eight columns of which seven are hairlines is not a chart of anything
  if (weeks.filter((w) => w.entries + w.tasks > 0).length < 3) return null;

  return (
    <Card className="pad">
      <div className="flex items-baseline justify-between gap-2">
        <h2 className="m-0 font-display text-[15px] font-bold">{t('progress.weekly')}</h2>
        <span className="flex items-center gap-2 text-[11px] text-text-3">
          <span className="inline-flex items-center gap-1"><i className="h-2 w-2 pill bg-primary" />{t('progress.entriesShort')}</span>
          <span className="inline-flex items-center gap-1"><i className="h-2 w-2 pill bg-success" />{t('progress.tasksShort')}</span>
        </span>
      </div>
      {/* stretch, not end: with `items-end` each column shrank to its content and the percentage
          heights inside had nothing to resolve against, so every bar drew as a hairline */}
      <div role="img" aria-label={t('progress.weekly')} className="mt-3 flex items-stretch gap-1.5" style={{ height: 76 }}>
        {weeks.map((w) => (
          <div key={w.key} className="flex min-w-0 flex-1 flex-col justify-end gap-[2px]" title={`${w.entries} · ${w.tasks}`}>
            {w.tasks > 0 && <div className="w-full rounded-t-mark bg-success" style={{ height: `${(w.tasks / top) * 100}%` }} />}
            {w.entries > 0 && <div className={clsx('w-full bg-primary', w.tasks ? '' : 'rounded-t-mark')} style={{ height: `${(w.entries / top) * 100}%` }} />}
            {w.tasks + w.entries === 0 && <div className="h-[3px] w-full pill bg-panel-3" />}
          </div>
        ))}
      </div>
      <div className="mt-1.5 flex justify-between text-[11px] text-text-3">
        <span>{t('progress.weeksAgo', { count: 8 })}</span><span>{t('progress.thisWeek')}</span>
      </div>
    </Card>
  );
}

/** 28 days, each cell carrying that day's mood. Fixed cells, left-aligned: never stretched to fill. */
function Presence() {
  const { t, lang } = useT();
  const { data, today } = usePortal();
  const byDay = useMemo(() => group(data.checkins), [data.checkins]);
  const map = new Map(byDay.map((d) => [d.day, d.mean]));
  const days: string[] = [];
  for (let i = 27; i >= 0; i--) days.push(shift(today, -i));
  const done = days.filter((d) => map.has(d)).length;

  return (
    <Card className="pad">
      <div className="flex items-baseline justify-between gap-2">
        <h2 className="m-0 font-display text-[15px] font-bold">{t('progress.presence')}</h2>
        <span className="text-[13px] tabular-nums text-text-3">{t('progress.presenceOf', { done, total: 28 })}</span>
      </div>
      <div role="img" aria-label={t('progress.presenceOf', { done, total: 28 })} className="mt-3 grid w-fit grid-cols-7 gap-[3px]">
        {days.map((d) => {
          const v = map.get(d);
          return (
            <span key={d} title={v ? `${fmtDate(d, lang)}: ${t(`mood.${Math.round(v)}`)}` : fmtDate(d, lang)}
              className="h-3.5 w-3.5 rounded-mark"
              style={{
                background: v === undefined ? 'var(--panel-3)' : 'var(--primary)',
                opacity: v === undefined ? 1 : 0.35 + ((v - 1) / 4) * 0.65,
              }} />
          );
        })}
      </div>
    </Card>
  );
}

/** The trajectory of what the therapist sent, per instrument. */
function Measures() {
  const { t, lang } = useT();
  const { data } = usePortal();
  const codes = [...new Set(data.measures.map((m) => m.instrument))];
  if (!codes.length) return null;
  return (
    <Card className="pad">
      <h2 className="m-0 font-display text-[15px] font-bold">{t('progress.measures')}</h2>
      <div className="mt-2 grid gap-3">
        {codes.map((code) => {
          const rows = data.measures.filter((m) => m.instrument === code)
            .slice().sort((a, b) => a.filled_at.localeCompare(b.filled_at));
          const last = rows[rows.length - 1];
          return (
            <div key={code}>
              <div className="flex items-baseline justify-between gap-2">
                <span className="min-w-0 truncate text-[13px] font-medium">{measureLabel(t, last)}</span>
                <span className="flex-none text-[12px] text-text-3">{fmtDate(last.filled_at, lang)}</span>
              </div>
              {/* Two answers are not a curve. Drawn as one, 9 → 6 is ten pixels of slope across six
                  hundred, which reads as a divider; said as «9 → 6» it is the whole of what happened.
                  From three answers on there is a shape worth a chart, and its axis follows the data
                  rather than the ceiling of the scale. */}
              {rows.length === 2 && (
                <div className="mt-0.5 flex items-center gap-2 text-[13px]">
                  <span className="text-text-3">{fmtDate(rows[0].filled_at, lang)}</span>
                  <span className="font-display font-bold tabular-nums">{rows[0].score}</span>
                  <span aria-hidden className="text-text-3">→</span>
                  <span className="font-display font-bold tabular-nums">{rows[1].score}</span>
                </div>
              )}
              {rows.length > 2 && (
                <TrendChart className="mt-1" height={56} tone="violet" plain
                  max={Math.max(2, ...rows.map((m) => m.score)) * 1.15}
                  points={rows.map((m) => ({ x: Date.parse(m.filled_at), y: m.score, label: `${fmtDate(m.filled_at, lang)}: ${m.score}` }))} />
              )}
            </div>
          );
        })}
      </div>
    </Card>
  );
}

// ---------------------------------------------------------------------------- helpers

/** Check-ins grouped by local day: the mean of the day, and its spread when there was more than one. */
function group(checkins: { mood: number; at: string }[]): Day[] {
  const by = new Map<string, number[]>();
  checkins.forEach((c) => {
    const key = dayInZone(new Date(c.at));
    const list = by.get(key);
    if (list) list.push(c.mood); else by.set(key, [c.mood]);
  });
  return [...by.entries()].sort(([a], [b]) => a.localeCompare(b)).map(([day, xs]) => ({
    day, n: xs.length, mean: avg(xs), lo: Math.min(...xs), hi: Math.max(...xs),
  }));
}
const avg = (xs: number[]) => (xs.length ? xs.reduce((a, b) => a + b, 0) / xs.length : 0);
const DAY = 86400000;
const daysAgo = (day: string, today: string) => Math.round((Date.parse(today) - Date.parse(day)) / DAY);
const shift = (day: string, by: number) => new Date(Date.parse(day) + by * DAY).toISOString().slice(0, 10);
