// The mood chart, drawn so that it says something.
//
// The old one plotted raw daily singletons on a 1–5 axis with no reference of any kind, inside an SVG
// that the browser then magnified almost three times — Taras said it made him want to laugh, and he was
// right twice over. What a single-item daily score needs is aggregation (a 7-day rolling mean), a
// comparison to the person's *own* baseline rather than the ceiling of the scale (Oura's balance model),
// and an axis labelled in words rather than in numbers nobody agreed on.
//
// Everything here is drawn at one unit per CSS pixel: the viewBox follows the measured container, so a
// 1.5px line is 1.5px at 360px wide and at 920px wide.
import { useEffect, useRef, useState } from 'react';
import { useT } from '../lib/i18n';
import { fmtDate } from '../lib/format';

export type Day = { day: string; mean: number; lo: number; hi: number; n: number };

/** How many days of history each state of the drawing needs. Below 2 there is nothing to draw at all. */
export const NEED_MEAN = 7;
export const NEED_BASELINE = 14;
/** Until this many days, the days themselves are drawn alongside the mean. */
export const NEED_RAW = 21;

export function MoodChart({ days, baseline, marks, height = 180 }:
  { days: Day[]; baseline: number | null; marks: string[]; height?: number }) {
  const { t, lang } = useT();
  const box = useRef<HTMLDivElement>(null);
  const [w, setW] = useState(0);
  useEffect(() => {
    const el = box.current;
    if (!el || typeof ResizeObserver === 'undefined') return;
    const ro = new ResizeObserver((e) => setW(Math.round(e[0].contentRect.width)));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);
  const width = w || 640;

  // a gutter for the axis words: they used to be drawn over the drawing itself
  const padL = 78, padR = 4, padT = 12, padB = 26;
  const x0 = days[0]?.day ?? '', x1 = days[days.length - 1]?.day ?? '';
  const t0 = Date.parse(x0), t1 = Date.parse(x1);
  const sx = (d: string) => (t1 === t0 ? width / 2 : padL + ((Date.parse(d) - t0) / (t1 - t0)) * (width - padL - padR));
  // The axis follows the data, not the scale. Most people live inside one or two steps of a five-step
  // scale, so a fixed 1–5 axis draws a flat thread across an empty box and hides the very movement the
  // screen exists to show. The window never shrinks below two steps, so a calm month still reads as calm.
  // From the means, not from every extreme: one evening at 1 and one at 5 on the same day forced the
  // full scale back open, which is exactly the flat thread in an empty box this was meant to avoid.
  const vals = days.map((d) => d.mean).concat(baseline === null ? [] : [baseline]);
  let lo = Math.floor(Math.min(...vals) - 0.25), hi = Math.ceil(Math.max(...vals) + 0.25);
  while (hi - lo < 2) { if (lo > 1) lo -= 1; else if (hi < 5) hi += 1; else break; }
  lo = Math.max(1, lo); hi = Math.min(5, hi);
  const ticks: number[] = [];
  for (let v = hi; v >= lo; v--) ticks.push(v);

  const sy = (v: number) => padT + (1 - (v - lo) / Math.max(1, hi - lo)) * (height - padT - padB);
  const base = height - padB;

  // A centred seven-day mean over twelve points is a straight line by construction, so the days
  // themselves stay visible until there are enough of them for the shape to be the shape.
  const smooth = days.length >= NEED_MEAN;
  const rawToo = days.length < NEED_RAW;
  const line = (pts: Day[], key: (d: Day) => number) =>
    pts.map((d, i) => `${i ? 'L' : 'M'}${sx(d.day).toFixed(1)},${sy(key(d)).toFixed(1)}`).join(' ');

  const mean = smooth ? rolling(days, NEED_MEAN) : days;
  const band = days.filter((d) => d.n > 1);

  return (
    <div ref={box} className="w-full">
      <svg viewBox={`0 0 ${width} ${height}`} width="100%" height={height} className="block"
        role="img" aria-label={t('progress.moodChart')}>
        {/* the axis speaks in words: nobody knows what 3.4 out of 5 feels like */}
        {ticks.map((v) => (
          <g key={v}>
            <line x1={padL} x2={width - padR} y1={sy(v)} y2={sy(v)} stroke="var(--line)" strokeWidth="1" />
            <text x={padL - 8} y={sy(v) + 4} fontSize="11" fill="var(--text-3)" fontFamily="inherit" textAnchor="end">{t(`mood.${v}`)}</text>
          </g>
        ))}

        {/* the person's own baseline, not the ceiling of the scale */}
        {baseline !== null && (
          <>
            <line x1={padL} x2={width - padR} y1={sy(baseline)} y2={sy(baseline)}
              stroke="var(--text-3)" strokeWidth="1" strokeDasharray="3 4" />
            <text x={width - padR} y={sy(baseline) - 5} fontSize="11" fill="var(--text-3)" fontFamily="inherit" textAnchor="end">
              {t('progress.yourBaseline')}
            </text>
          </>
        )}

        {/* on a day with more than one entry, the spread is part of the truth */}
        {band.map((d) => (
          <line key={d.day} x1={sx(d.day)} x2={sx(d.day)} y1={sy(d.hi)} y2={sy(d.lo)}
            stroke="var(--primary)" strokeOpacity=".22" strokeWidth="6" strokeLinecap="round" />
        ))}

        <path d={line(mean, (d) => d.mean)} fill="none" stroke="var(--primary)"
          className="ink-line" strokeLinejoin="round" strokeLinecap="round" />

        {/* raw days while there are few of them: at sixty they are noise, at twelve they are the data */}
        {rawToo && days.map((d) => (
          <circle key={d.day} cx={sx(d.day)} cy={sy(d.mean)} r="3.5" fill="var(--panel)" stroke="var(--primary)" strokeWidth="1.5">
            <title>{`${fmtDate(d.day, lang)}: ${t(`mood.${Math.round(d.mean)}`)}`}</title>
          </circle>
        ))}

        {/* what happened, on the baseline — never on the line itself, where it would read as a value */}
        {marks.map((m) => (
          <line key={m} x1={sx(m)} x2={sx(m)} y1={base} y2={base + 5} stroke="var(--text-3)" strokeWidth="1.5" strokeLinecap="round" />
        ))}
        <line x1={padL} x2={width - padR} y1={base} y2={base} stroke="var(--line-strong)" strokeWidth="1" />

        <text x={padL} y={height - 6} fontSize="11" fill="var(--text-3)" fontFamily="inherit">{fmtDate(x0, lang, 'd MMM')}</text>
        <text x={width - padR} y={height - 6} fontSize="11" fill="var(--text-3)" fontFamily="inherit" textAnchor="end">{t('common.today')}</text>
      </svg>
    </div>
  );
}

/** A centred rolling mean: the shape of the month, not the noise of one evening. */
function rolling(days: Day[], win: number): Day[] {
  const half = Math.floor(win / 2);
  return days.map((d, i) => {
    const from = Math.max(0, i - half), to = Math.min(days.length, i + half + 1);
    const slice = days.slice(from, to);
    return { ...d, mean: slice.reduce((a, x) => a + x.mean, 0) / slice.length };
  });
}
