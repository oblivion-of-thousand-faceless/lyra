import * as D from '@radix-ui/react-dialog';
import type { ReactNode } from 'react';
import { clsx } from 'clsx';
import { useT } from '@/lib/i18n';
import { IconClose } from '@/components/icons/Icons';

/** A modal: from the bottom on a phone (bottom sheet), centred on desktop. */
export function Dialog({ open, onOpenChange, title, children, wide, description, footer }:
  { open: boolean; onOpenChange: (o: boolean) => void; title: ReactNode; children: ReactNode; wide?: boolean; description?: ReactNode;
    /** The row of actions. Given here it stays on screen; left inside `children` it scrolls away —
     *  the app-setup dialog's «Підключити» sat exactly on the panel's bottom edge, sliced in half,
     *  with no scrollbar and nothing to say the rest of it was below. */
    footer?: ReactNode }) {
  const { t } = useT();
  return (
    <D.Root open={open} onOpenChange={onOpenChange}>
      <D.Portal>
        <D.Overlay className="fixed inset-0 z-40 bg-[var(--backdrop)] backdrop-blur-[2px] fade-in" />
        <D.Content
          // slide-up is kept for the phone only: on desktop the shift to the centre lives in the
          // translate property (Tailwind utilities), and pop-in touches opacity and scale only — otherwise
          // the two shifts add up and the window first flashes in the top left corner (Taras, 2026-09-16)
          // the radius and the lift come from the skin, like every other surface; and at exactly the
          // breakpoint where it stops being a sheet it needs a gutter, or its corners sit on the edge
          className={clsx('fixed z-50 bg-panel outline-none slide-up [border-radius:var(--r-card)_var(--r-card)_0_0] [box-shadow:var(--shadow-lg)]',
            'inset-x-0 bottom-0 max-h-[92dvh] overflow-y-auto',
            'sm:inset-auto sm:left-1/2 sm:top-1/2 sm:-translate-x-1/2 sm:-translate-y-1/2 sm:max-h-[88dvh] sm:w-[calc(100%-48px)] sm:pop-in sm:[border-radius:var(--r-card)]',
            wide ? 'sm:max-w-3xl' : 'sm:max-w-lg')}
        >
          <div className="sticky top-0 z-10 flex items-start justify-between gap-3 border-b border-line bg-panel px-5 py-3">
            <div>
              <D.Title className="m-0 text-lg font-bold">{title}</D.Title>
              {description ? <D.Description className="m-0 text-sm text-text-3">{description}</D.Description> : <D.Description className="sr-only">{title}</D.Description>}
            </div>
            <D.Close className="pill p-1.5 text-text-3 hover:bg-panel-3" aria-label={t('common.close')}><IconClose size={18} /></D.Close>
          </div>
          <div className="px-5 py-4">{children}</div>
          {footer && (
            <div className="sticky bottom-0 z-10 flex flex-wrap items-center justify-end gap-2 border-t border-line bg-panel px-5 py-3 pb-[max(0.75rem,env(safe-area-inset-bottom))]">
              {footer}
            </div>
          )}
        </D.Content>
      </D.Portal>
    </D.Root>
  );
}
