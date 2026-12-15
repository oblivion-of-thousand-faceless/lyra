// The round "Create" button in the bottom right — on every screen. The product's primary action
// does not compete with search for the same shape in the top bar (research 4).
import { useState } from 'react';
import { Plus } from 'lucide-react';
import { clsx } from 'clsx';
import { useT } from '@/lib/i18n';
import { CreateMenu } from './CreateMenu';

export function CreateFab({ onCapture }: { onCapture: () => void }) {
  const { t } = useT();
  const [open, setOpen] = useState(false);
  return (
    <div data-app-fab className="fixed bottom-[calc(72px+env(safe-area-inset-bottom))] right-4 z-30 md:bottom-8 md:right-[max(1rem,calc(50vw-590px-4.5rem))]">
      <CreateMenu onCapture={onCapture} onOpenChange={setOpen} trigger={
        <button aria-label={t('create.title')} title={t('create.title')}
          className="flex h-14 w-14 items-center justify-center rounded-full bg-cta text-cta-ink shadow-[var(--shadow-cta)] transition-colors hover:bg-cta-hover">
          {/* only the plus rotates: rotating the button would widen its box and push the menu sideways */}
          <Plus size={26} className={clsx('transition-transform duration-200', open && 'rotate-45')} />
        </button>
      } />
    </div>
  );
}
