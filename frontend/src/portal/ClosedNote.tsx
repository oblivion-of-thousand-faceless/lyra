// One line, once. Not a full-screen farewell, not a summary of the therapy, not a paywall — the
// evidence on endings is clear that a ceremony here lands as loss. It says where things are and goes
// away for good when dismissed.
import { useState } from 'react';
import { IconClose } from '../components/icons/Icons';
import { useT } from '../lib/i18n';

const KEY = 'lyra.portal.closedNote';

export function ClosedNote({ at, onArchive }: { at: string; onArchive: () => void }) {
  const { t } = useT();
  const [gone, setGone] = useState(() => {
    try { return localStorage.getItem(KEY) === at; } catch { return false; }
  });
  if (gone) return null;
  const dismiss = () => {
    try { localStorage.setItem(KEY, at); } catch { /* private mode */ }
    setGone(true);
  };
  return (
    <div className="pad-row flex items-center gap-3 rounded-inner border border-line bg-panel">
      <p className="m-0 min-w-0 flex-1 text-[14px] text-text-2">
        {t('portal.closed.line')}{' '}
        <button onClick={onArchive} className="font-semibold text-primary hover:underline">{t('portal.tab.archive')}</button>
      </p>
      <button onClick={dismiss} aria-label={t('common.close')} className="flex-none pill p-0.5 text-text-3 hover:bg-panel-3"><IconClose size={16} /></button>
    </div>
  );
}
