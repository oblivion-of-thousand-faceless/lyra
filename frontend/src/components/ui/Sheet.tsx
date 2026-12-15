// A panel for "looking at one thing". On a phone it comes from the bottom. On desktop it is centred,
// with the backdrop visible around it: the eye goes to the centre, not to the right edge (Taras, 2026-09-15).
import * as D from '@radix-ui/react-dialog';
import type { ReactNode } from 'react';
import { clsx } from 'clsx';
import { useT } from '@/lib/i18n';
import { IconClose } from '@/components/icons/Icons';

export function Sheet({ open, onOpenChange, title, description, header, footer, children, className, width = 'md' }:
  { open: boolean; onOpenChange: (o: boolean) => void; title: string; description?: string;
    header?: ReactNode; footer?: ReactNode; children: ReactNode; className?: string; width?: 'md' | 'lg' }) {
  const { t } = useT();
  return (
    <D.Root open={open} onOpenChange={onOpenChange}>
      <D.Portal>
        <D.Overlay className="fixed inset-0 z-40 bg-[var(--backdrop)] backdrop-blur-[3px] fade-in" />
        <D.Content
          className={clsx('fixed z-50 flex flex-col overflow-hidden bg-panel [box-shadow:var(--shadow-lg)] outline-none',
            'inset-x-0 bottom-0 max-h-[92dvh] rounded-t-card slide-up',
            // translate stays a translate property (Tailwind utilities), and pop-in animates only opacity and scale: otherwise the two shifts added up and the panel first appeared in the top left
            'sm:inset-auto sm:left-1/2 sm:top-1/2 sm:max-h-[86dvh] sm:w-[calc(100%-48px)] sm:-translate-x-1/2 sm:-translate-y-1/2 sm:rounded-card sm:pop-in',
            width === 'lg' ? 'sm:max-w-[820px]' : 'sm:max-w-[640px]',
            className)}
        >
          <D.Title className="sr-only">{title}</D.Title>
          <D.Description className="sr-only">{description ?? title}</D.Description>
          <div className="relative flex-none">
            {header}
            <D.Close className="absolute right-4 top-4 pill bg-panel p-2 text-text-2 hover:bg-panel-2" aria-label={t('common.close')}><IconClose size={18} /></D.Close>
          </div>
          <div className="min-h-0 flex-1 overflow-y-auto">{children}</div>
          {footer && <div className="flex-none border-t border-line bg-panel px-5 py-4" style={{ paddingBottom: 'calc(16px + env(safe-area-inset-bottom))' }}>{footer}</div>}
        </D.Content>
      </D.Portal>
    </D.Root>
  );
}
