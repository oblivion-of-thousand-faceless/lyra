// Hand-rolled SVG charts, no dependencies, both themes. The bar is Apple Health:
// one line, a soft fill beneath it, a quiet grid, the last point emphasised, date labels
// at the edges. The value is read from the number next to it, not from axis labels (research 5).
import { clsx } from 'clsx';
import { useEffect, useId, useRef, useState } from 'react';

/**
 * The drawing is measured, not stretched. A chart drawn in a fixed 320-unit box and then handed
 * `w-full` is scaled by the browser as a whole: in a 920px column every stroke, dot and date label
 * grows by 2.9x, which is how the mood chart ended up with labels bigger than the card's own title
 * (Taras, 2026-09-19). One SVG unit has to stay one CSS pixel, so the viewBox follows the container.
 */
function useWidth<T extends HTMLElement>(fallback: number) {
  const ref = useRef<T>(null);
  const [w, setW] = useState(0);
  useEffect(() => {
    const el = ref.current;
    if (!el || typeof ResizeObserver === 'undefined') return;
    const ro = new ResizeObserver((e) => setW(Math.round(e[0].contentRect.width)));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);
  return [ref, w || fallback] as const;
}

type Tone = 'primary' | 'success' | 'warning' | 'danger' | 'violet';

/** A trend line with the area under it. Bands are quiet horizontal zones, for example "moderate" and "severe". */
export function TrendChart({ points, max, min = 0, height = 96, className, tone = 'primary', bands, labels, ticks, plain }:
  { points: { x: number; y: number; label?: string }[]; max: number; min?: number; height?: number; className?: string; tone?: Tone;
    bands?: { from: number; to: number; tone: string; label?: string }[]; labels?: [string, string]; ticks?: number[];
    /** A small trajectory beside a number: a line and its ends, without the emphasis of a full chart. */
    plain?: boolean }) {
  const id = useId();
  const [box, w] = useWidth<HTMLDivElement>(320);
  const padX = 8, padTop = 10, padBottom = labels ? 22 : 8;
  if (!points.length) return null;
  const xs = points.map((p) => p.x);
  const x0 = Math.min(...xs), x1 = Math.max(...xs);
  const sx = (x: number) => (x1 === x0 ? w / 2 : padX + ((x - x0) / (x1 - x0)) * (w - padX * 2));
  const sy = (y: number) => padTop + (1 - (y - min) / Math.max(1, max - min)) * (height - padTop - padBottom);
  const line = points.map((p, i) => `${i ? 'L' : 'M'}${sx(p.x).toFixed(1)},${sy(p.y).toFixed(1)}`).join(' ');
  const area = `${line} L${sx(x1).toFixed(1)},${(height - padBottom).toFixed(1)} L${sx(x0).toFixed(1)},${(height - padBottom).toFixed(1)} Z`;
  const color = `var(--${tone})`;
  const last = points[points.length - 1];
  return (
    <div ref={box} className={clsx('w-full', className)}>
    <svg viewBox={`0 0 ${w} ${height}`} width="100%" height={height} className="block" role="img" aria-label={last.label ?? String(last.y)}>
      <defs>
        <linearGradient id={`g${id}`} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor={color} stopOpacity=".28" />
          <stop offset="100%" stopColor={color} stopOpacity="0" />
        </linearGradient>
      </defs>
      {/* a band says what it is. Two tinted rectangles behind a line are a shape, and the axis is
          "labelled in words wherever the numbers mean nothing on their own" — a score of 6 on a 0–27
          scale means nothing to the person being asked about it */}
      {bands?.map((b, i) => (
        <g key={i}>
          <rect x={0} width={w} y={sy(Math.min(b.to, max))} height={Math.max(0, sy(b.from) - sy(Math.min(b.to, max)))} fill={`var(--${b.tone}-soft)`} className="band" />
          {b.label && <text x={w - padX} y={sy(Math.min(b.to, max)) + 12} fontSize={10} fill={`var(--${b.tone})`} fontFamily="inherit" textAnchor="end">{b.label}</text>}
        </g>
      ))}
      {(ticks ?? []).map((tv) => <line key={tv} x1={padX} x2={w - padX} y1={sy(tv)} y2={sy(tv)} stroke="var(--line)" strokeDasharray="2 4" />)}
      {!plain && <path d={area} fill={`url(#g${id})`} />}
      {/* the weight of a line is the skin's business, like every other piece of ink here */}
      <path d={line} fill="none" stroke={color} className="ink-line" strokeLinejoin="round" strokeLinecap="round" />
      {!plain && points.length > 1 && points.slice(0, -1).map((p, i) => <circle key={i} cx={sx(p.x)} cy={sy(p.y)} r={2.5} fill="var(--panel)" stroke={color} strokeWidth={1.5}><title>{p.label ?? p.y}</title></circle>)}
      <circle cx={sx(last.x)} cy={sy(last.y)} r={plain ? 2.5 : 4} fill={color}><title>{last.label ?? last.y}</title></circle>
      {labels && (
        <>
          <text x={padX} y={height - 6} fontSize={11} fill="var(--text-3)" fontFamily="inherit">{labels[0]}</text>
          <text x={w - padX} y={height - 6} fontSize={11} fill="var(--text-3)" fontFamily="inherit" textAnchor="end">{labels[1]}</text>
        </>
      )}
    </svg>
    </div>
  );
}

/** A small axis-free line — inline, right next to the number. */
export function Sparkline({ points, max, min = 0, height = 40, className, tone = 'primary' }:
  { points: { x: number; y: number; label?: string }[]; max: number; min?: number; height?: number; className?: string; tone?: Tone; bands?: unknown }) {
  return <TrendChart points={points} max={max} min={min} height={height} className={className} tone={tone} />;
}

/** Bars by day: mood 1–5 over 30 days. An empty day gets a quiet tick, so the silence is visible too. */
export function DayBars({ days, className }: { days: { key: string; value: number | null; label: string; tone?: Tone }[]; className?: string }) {
  return (
    <div className={clsx('flex h-16 items-end gap-[3px]', className)} role="img">
      {days.map((d) => (
        <div key={d.key} title={d.label} className="flex min-w-0 flex-1 items-end" style={{ height: '100%' }}>
          <div className="w-full rounded-mark" style={{
            height: d.value === null ? '4px' : `${Math.max(12, (d.value / 5) * 100)}%`,
            background: d.value === null ? 'var(--panel-3)' : `var(--${d.tone ?? 'primary'})`,
            opacity: d.value === null ? 1 : 0.55 + (d.value / 5) * 0.45,
          }} />
        </div>
      ))}
    </div>
  );
}

export function Bar({ value, max, tone = 'primary', className }: { value: number; max: number; tone?: Tone; className?: string }) {
  const pct = Math.max(0, Math.min(100, (value / Math.max(1, max)) * 100));
  return (
    <div className={clsx('h-2 w-full overflow-hidden pill bg-panel-3', className)}>
      <div className="h-full pill transition-[width] duration-500" style={{ width: `${pct}%`, background: `var(--${tone})` }} />
    </div>
  );
}
