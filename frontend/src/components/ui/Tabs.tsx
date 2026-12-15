import * as T from '@radix-ui/react-tabs';
import { clsx } from 'clsx';
import type { ReactNode } from 'react';

export function Tabs({ value, onValueChange, items, children, className }:
  { value: string; onValueChange: (v: string) => void; items: { value: string; label: ReactNode; badge?: ReactNode }[]; children: ReactNode; className?: string }) {
  // There are five tabs, and on a phone all five have to be visible: they split the width evenly
  // and use a smaller label. A tab clipped out of sight is the same as not having it at all.
  return (
    <T.Root value={value} onValueChange={onValueChange} className={clsx('min-w-0 w-full', className)}>
      <T.List className="scroll-x no-scrollbar flex w-full gap-0.5 border-b border-line px-1 -mx-1 sm:gap-1">
        {items.map((it) => (
          <T.Trigger key={it.value} value={it.value}
            className={clsx('relative min-w-0 flex-1 whitespace-nowrap px-1.5 py-2.5 text-xs font-semibold text-text-3 transition-colors hover:text-text sm:flex-none sm:px-3 sm:text-sm',
              'data-[state=active]:text-text after:absolute after:inset-x-2 after:-bottom-px after:h-0.5 after:rounded-full after:bg-primary after:opacity-0 data-[state=active]:after:opacity-100')}>
            {it.label}{it.badge !== undefined && it.badge !== null && it.badge !== 0 && <span className="ml-1.5 rounded-full bg-panel-3 px-1.5 text-[11px] text-text-2">{it.badge}</span>}
          </T.Trigger>
        ))}
      </T.List>
      {children}
    </T.Root>
  );
}
export const TabPanel = ({ value, children }: { value: string; children: ReactNode }) => (
  <T.Content value={value} className="pt-4 outline-none fade-in">{children}</T.Content>
);
