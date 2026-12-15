import { useId } from 'react';
import * as Tip from '@radix-ui/react-tooltip';
import * as Sw from '@radix-ui/react-switch';
import * as Menu from '@radix-ui/react-dropdown-menu';
import { clsx } from 'clsx';
import type { ReactNode } from 'react';

export function Tooltip({ label, children }: { label: ReactNode; children: ReactNode }) {
  return (
    <Tip.Provider delayDuration={300}>
      <Tip.Root>
        <Tip.Trigger asChild>{children}</Tip.Trigger>
        <Tip.Portal>
          <Tip.Content sideOffset={6} className="z-50 rounded-field bg-cta px-2.5 py-1.5 text-xs text-cta-ink [box-shadow:var(--shadow-lg)] fade-in">{label}</Tip.Content>
        </Tip.Portal>
      </Tip.Root>
    </Tip.Provider>
  );
}

/**
 * A switch with a name.
 *
 * Radix renders `<button role="switch">`, and a button is not a labelable element — so wrapping it in
 * a `<label>` gave it nothing at all: every switch in the product announced itself as "switch, on" and
 * nine of them in a row said the same thing. The label is tied to the control by id, and a switch with
 * no visible label must be given `name` instead.
 */
export function Switch({ checked, onCheckedChange, label, name, disabled }:
  { checked: boolean; onCheckedChange: (v: boolean) => void; label?: ReactNode; name?: string; disabled?: boolean }) {
  const id = useId();
  return (
    <span className={clsx('inline-flex items-center gap-3', disabled && 'opacity-50')}>
      <Sw.Root checked={checked} onCheckedChange={onCheckedChange} disabled={disabled}
        id={id} aria-labelledby={label ? `${id}-label` : undefined} aria-label={label ? undefined : name}
        className="relative h-6 w-11 pill bg-line-strong transition-colors data-[state=checked]:bg-primary">
        <Sw.Thumb className="block h-5 w-5 translate-x-0.5 pill border border-line bg-panel transition-transform data-[state=checked]:translate-x-[22px]" />
      </Sw.Root>
      {label && <label id={`${id}-label`} htmlFor={id} className="cursor-pointer text-sm">{label}</label>}
    </span>
  );
}

export function Dropdown({ trigger, items }: { trigger: ReactNode; items: { label: ReactNode; onSelect: () => void; danger?: boolean; icon?: ReactNode }[] }) {
  return (
    <Menu.Root modal={false}>
      <Menu.Trigger asChild>{trigger}</Menu.Trigger>
      <Menu.Portal>
        <Menu.Content align="end" sideOffset={6} className="z-50 min-w-[180px] rounded-inner border border-line bg-panel p-1 [box-shadow:var(--shadow-lg)] fade-in">
          {items.map((it, i) => (
            <Menu.Item key={i} onSelect={it.onSelect}
              className={clsx('flex cursor-pointer items-center gap-2 rounded-field px-3 py-2 text-sm outline-none data-[highlighted]:bg-panel-3', it.danger && 'text-danger')}>
              {it.icon}{it.label}
            </Menu.Item>
          ))}
        </Menu.Content>
      </Menu.Portal>
    </Menu.Root>
  );
}

export function Kbd({ children }: { children: ReactNode }) {
  return <kbd className="rounded border border-line-strong bg-panel-2 px-1.5 py-0.5 font-sans text-[11px] text-text-2">{children}</kbd>;
}

/**
 * One choice out of a few, as a row of segments.
 *
 * `role="radiogroup"` and `aria-checked`, because a screen reader was told nothing at all about which
 * segment was chosen — and the print sheet uses the same attribute to keep only the chosen one, so a
 * printed protocol says «середній» rather than listing all four levels of risk.
 */
export function Segmented<T extends string>({ value, onChange, options, label }:
  { value: T; onChange: (v: T) => void; options: { value: T; label: ReactNode }[]; label?: string }) {
  return (
    <div role="radiogroup" aria-label={label} className="inline-flex pill border border-line-strong bg-panel p-0.5">
      {options.map((o) => (
        <button key={o.value} type="button" role="radio" aria-checked={value === o.value} onClick={() => onChange(o.value)}
          className={clsx('pill px-3 py-1 text-xs font-semibold transition-colors', value === o.value ? 'bg-cta text-cta-ink' : 'text-text-2 hover:bg-panel-3')}>
          {o.label}
        </button>
      ))}
    </div>
  );
}

export function Status({ status, t }: { status: 'idle' | 'dirty' | 'saving' | 'error'; t: (k: string) => string }) {
  if (status === 'idle') return null;
  const cls = status === 'error' ? 'text-danger' : status === 'saving' ? 'text-text-3' : 'text-warning';
  return <span className={clsx('text-xs', cls)}>{status === 'saving' ? t('common.saving') : status === 'error' ? t('common.error') : t('common.unsaved')}</span>;
}

export function PageHeader({ title, sub, action }: { title: ReactNode; sub?: ReactNode; action?: ReactNode }) {
  return (
    <div className="flex flex-wrap items-end justify-between gap-3 mb-4">
      <div className="min-w-0">
        <h1 className="m-0 text-2xl font-bold tracking-tight">{title}</h1>
        {sub && <div className="text-sm text-text-3 mt-0.5">{sub}</div>}
      </div>
      {action && <div className="flex flex-wrap items-center gap-2">{action}</div>}
    </div>
  );
}
