// "Щоденник" — what the person wrote themselves, in two views: the entries, and what they add up to.
//
// It is deliberately not a container for five kinds of thing. Documents from the therapist and the
// results of questionnaires they sent belong next to the session they came from, not inside someone's
// diary: a client looking for a PDF will not go hunting in their own journal. Goals and habits are not
// here and never will be — they belong to the method app (Taras, 2026-09-19).
import { clsx } from 'clsx';
import { useT } from '../lib/i18n';
import { ProgressTab } from './ProgressTab';
import { JournalTab } from './JournalTab';

type Part = 'entries' | 'progress';

export function RecordTab({ part, onPart }: { part?: string; onPart: (p: Part) => void }) {
  const { t } = useT();
  const here: Part = part === 'progress' ? 'progress' : 'entries';
  const parts: { key: Part; label: string }[] = [
    { key: 'entries', label: t('portal.record.entries') },
    { key: 'progress', label: t('portal.record.progress') },
  ];

  return (
    <div className="stack">
      <div className="scroll-x -mx-1 flex gap-1 px-1">
        {parts.map((p) => (
          <button key={p.key} onClick={() => onPart(p.key)} aria-current={here === p.key ? 'true' : undefined}
            className={clsx('flex-none pill px-4 py-2 text-[14px] font-semibold transition-colors',
              here === p.key ? 'bg-cta text-cta-ink' : 'bg-panel text-text-2 hover:bg-panel-2')}>
            {p.label}
          </button>
        ))}
      </div>

      {here === 'entries' && <JournalTab />}
      {here === 'progress' && <ProgressTab />}
    </div>
  );
}
