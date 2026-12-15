// A living logo: a lyre whose strings vibrate on hover, while a quiet aquamarine wave spreads slowly
// away from it. The wave is confined to whichever container is marked as its host — the top bar in the
// practice, the sidebar in the client's portal — and it starts exactly where the mark is, which is why
// the host is measured rather than assumed (it used to guess a <header> and, finding none in the
// portal, opened its light somewhere off to the side).
import { useCallback, useRef, useState } from 'react';
import { clsx } from 'clsx';

export function Logo({ size = 36, className }: { size?: number; className?: string }) {
  const [waves, setWaves] = useState<{ id: number; x: number; y: number }[]>([]);
  const ref = useRef<HTMLSpanElement>(null);
  const pluck = useCallback(() => {
    const el = ref.current;
    const r = el?.getBoundingClientRect();
    const host = el?.closest('[data-wave-host]')?.getBoundingClientRect();
    if (!r || !host) return;   // no host, no wave: better nothing than light from nowhere
    const id = Date.now();
    setWaves((w) => [...w.slice(-1), {
      id,
      x: r.left - host.left + r.width / 2,
      y: r.top - host.top + r.height / 2,
    }]);
    window.setTimeout(() => setWaves((w) => w.filter((v) => v.id !== id)), 4600);
  }, []);
  return (
    <>
      <span ref={ref} onMouseEnter={pluck} onFocus={pluck} className={clsx('lyre inline-block', className)} style={{ width: size, height: size }}>
        {/* No box. It used to be an app icon pasted into the interface — a navy tile with white
            strings, which on a light toolbar was the darkest object on the screen and on a night skin
            was a hole in it (Taras: "логотип жахливо виглядає"). The mark is drawn in the product's
            own ink now, with the accent kept for the strings, so it belongs to whatever skin is on. */}
        <svg viewBox="0 0 24 24" width={size} height={size} fill="none" aria-hidden="true">
          {/* two arms that flare at the tips, a yoke across them, three strings between: a closed U
              with a bar on top reads as a cup or a shield, which is what the first attempt drew */}
          <path className="lyre-frame" d="M5.6 4.2C5 11 6.6 15.4 12 19.2c5.4-3.8 7-8.2 6.4-15"
            stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
          <path d="M5.6 4.2c-.9-1-2.1-.7-2.5.5M18.4 4.2c.9-1 2.1-.7 2.5.5"
            stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" />
          <path d="M4.4 6.8h15.2" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" />
          <path className="lyre-string" style={{ animationDelay: '0ms' }} d="M9 8v5.6" stroke="var(--aqua, #1ef3e4)" strokeWidth="1.3" strokeLinecap="round" />
          <path className="lyre-string" style={{ animationDelay: '70ms' }} d="M12 8v7.2" stroke="var(--aqua, #1ef3e4)" strokeWidth="1.3" strokeLinecap="round" />
          <path className="lyre-string" style={{ animationDelay: '140ms' }} d="M15 8v5.6" stroke="var(--aqua, #1ef3e4)" strokeWidth="1.3" strokeLinecap="round" />
        </svg>
      </span>
      {waves.map((w) => (
        <span key={w.id} className="color-wave" style={{ ['--wx' as string]: `${w.x}px`, ['--wy' as string]: `${w.y}px` }} aria-hidden="true" />
      ))}
    </>
  );
}
