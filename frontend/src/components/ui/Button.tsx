import { clsx } from 'clsx';
import type { ButtonHTMLAttributes, ReactNode } from 'react';

type Variant = 'primary' | 'accent' | 'secondary' | 'ghost' | 'danger';
type Size = 'sm' | 'md' | 'lg' | 'icon';

/**
 * `primary` is the main action, and what colour that is depends on the world it lives in: navy on a
 * night sky is 1.15:1, so every Save button on the dark skins was a dark rectangle on a dark card.
 * Each skin names its own `--cta`, and the ink that stays legible on it.
 */
const VARIANTS: Record<Variant, string> = {
  primary: 'bg-cta text-cta-ink border-cta hover:bg-cta-hover',
  accent: 'bg-primary text-on-primary border-primary hover:brightness-110',
  secondary: 'bg-panel text-text border-line-strong hover:bg-panel-2',
  ghost: 'bg-transparent text-text-2 border-transparent hover:bg-panel-3',
  danger: 'bg-transparent text-danger border-danger hover:bg-danger-soft',
};
const SIZES: Record<Size, string> = {
  sm: 'h-8 px-3 text-xs',
  md: 'h-10 px-4 text-sm',
  lg: 'h-12 px-6 text-base',
  icon: 'h-9 w-9 p-0',
};

/**
 * `type` defaults to "button", not to the HTML default "submit".
 *
 * Inside a form every unmarked button submits it. The slot picker's day arrows are buttons; pressing
 * "next day" filed a reschedule request with no time chosen and closed the dialog, and `disabled` on
 * the real submit button does not help — a different submit button submits the form. Everything that
 * means to submit already says so.
 */
export function Button({ type = 'button', variant = 'secondary', size = 'md', className, loading, children, ref, ...rest }:
  ButtonHTMLAttributes<HTMLButtonElement>
  & { variant?: Variant; size?: Size; loading?: boolean; children?: ReactNode; ref?: React.Ref<HTMLButtonElement> }) {
  return (
    <button
      type={type}
      ref={ref}
      {...rest}
      disabled={rest.disabled || loading}
      className={clsx('pill inline-flex items-center justify-center gap-2 border font-semibold whitespace-nowrap transition-colors disabled:opacity-50 select-none',
        VARIANTS[variant], SIZES[size], className)}
    >
      {loading ? <span className="h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent" /> : children}
    </button>
  );
}
