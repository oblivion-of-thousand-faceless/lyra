import { clsx } from 'clsx';
import type { HTMLAttributes, ReactNode } from 'react';

/**
 * A card does not know how round it is, whether it has an edge or whether it lifts: it asks the skin.
 * `.surface` reads `--r-card`, `--edge` and `--elev`, so "paper and ink, lines only" and "soft, airy
 * and round" are the same component with different tokens (Taras, 2026-09-19: a skin must change the
 * design, not only the palette).
 */
export function Card({ className, children, ref, ...rest }:
  HTMLAttributes<HTMLElement> & { ref?: React.Ref<HTMLElement> }) {
  return <section {...rest} ref={ref} className={clsx('surface min-w-0', className)}>{children}</section>;
}
/**
 * A card title is a sentence, capitalised, in bold, with a grey remark beside it.
 * 11px all-caps read like an admin-panel utility label rather than the name of what is in the card.
 */
export function CardHeader({ title, action, className, sub }: { title: ReactNode; action?: ReactNode; sub?: ReactNode; className?: string }) {
  return (
    <div className={clsx('pad-x pad-head flex items-center justify-between gap-3', className)}>
      <div className="flex min-w-0 flex-wrap items-baseline gap-x-2 gap-y-0.5">
        <h3 className="m-0 font-display text-[16px] font-bold leading-tight text-text">{title}</h3>
        {/* `label` is where a skin's voice lives: quiet here, in wide caps under neon */}
        {sub && <span className="label text-[13px] text-text-3">{sub}</span>}
      </div>
      {action}
    </div>
  );
}
export function Chip({ tone = 'neutral', children, className, onClick, title }: { tone?: 'neutral' | 'ok' | 'warn' | 'danger' | 'active' | 'violet'; children: ReactNode; className?: string; onClick?: () => void; title?: string }) {
  const tones = {
    neutral: 'bg-panel-3 text-text-2', ok: 'bg-success-soft text-success', warn: 'bg-warning-soft text-warning',
    danger: 'bg-danger-soft text-danger', active: 'bg-primary-soft text-primary', violet: 'bg-violet-soft text-violet',
  };
  const Tag = onClick ? 'button' : 'span';
  return <Tag onClick={onClick} title={title} className={clsx('inline-flex items-center gap-1 pill px-2.5 py-0.5 text-xs font-semibold leading-5 whitespace-nowrap', tones[tone], onClick && 'hover:brightness-95', className)}>{children}</Tag>;
}
export function EmptyState({ icon, title, hint, action, className }: { icon?: ReactNode; title: ReactNode; hint?: ReactNode; action?: ReactNode; className?: string }) {
  return (
    <div className={clsx('flex flex-col items-center justify-center gap-2 px-6 py-10 text-center', className)}>
      {icon && <div className="text-text-3 [&>svg]:h-8 [&>svg]:w-8">{icon}</div>}
      <div className="font-semibold text-text-2">{title}</div>
      {hint && <div className="text-sm text-text-3 max-w-sm">{hint}</div>}
      {action && <div className="mt-2">{action}</div>}
    </div>
  );
}
/** A metric tile: a one-word label and a single large number — like the Atlas header. */
export function Stat({ label, value, tone, onClick }: { label: ReactNode; value: ReactNode; tone?: 'ok' | 'warn' | 'danger'; onClick?: () => void }) {
  const color = tone === 'ok' ? 'text-success' : tone === 'warn' ? 'text-warning' : tone === 'danger' ? 'text-danger' : 'text-text';
  const inner = (
    <>
      <div className="label flex items-center justify-between gap-2 text-[12px] font-medium text-text-3">{label}{onClick && <span aria-hidden className="text-text-3 transition-transform group-hover:translate-x-0.5">→</span>}</div>
      <div className={clsx('font-display text-[24px] font-extrabold leading-tight tabular-nums', color)}>{value}</div>
    </>
  );
  const cls = 'group surface surface-2 min-w-0 px-4 py-3 text-left';
  // a tile that can be pressed and looks pressable: an arrow, and it lifts on hover
  return onClick
    ? <button type="button" onClick={onClick} className={clsx(cls, 'transition hover:-translate-y-0.5 hover:shadow-[var(--shadow-2)]')}>{inner}</button>
    : <div className={cls}>{inner}</div>;
}
export function Skeleton({ className }: { className?: string }) {
  return <div className={clsx('animate-pulse rounded-field bg-panel-3', className)} />;
}
