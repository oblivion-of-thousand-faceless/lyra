// A journal entry: free text, "three good things", a CBT thought record. The read view is shared by the portal and the therapist.
import { clsx } from 'clsx';
import { useT } from '@/lib/i18n';
import { IconClose, IconEyeOff } from '@/components/icons/Icons';
import { fmtDateTime, fmtTime } from '@/lib/format';
import type { JournalEntry, Lang } from '@/lib/types';
import { Chip } from '@/components/ui/Card';

export const MOOD = ['', '😞', '🙁', '😐', '🙂', '😊'];
export const TAGS = ['sleep', 'work', 'family', 'friends', 'health', 'walk', 'sport', 'tired', 'anxiety', 'calm', 'food', 'alone', 'study', 'rest'];
export const THOUGHT_FIELDS = ['situation', 'thought', 'emotion', 'intensity', 'evidence_for', 'evidence_against', 'alternative', 'intensity_after'] as const;

/** Tags are stored either as a key (sleep) or as a free word — we show the translation when there is one. */
export function tagLabel(t: (k: string) => string, tag: string): string {
  const k = `tag.${tag}`, v = t(k);
  return v === k ? tag : v;
}

const FIELD_KEY: Record<string, string> = { situation: 'thought.situation', thought: 'thought.thought', emotion: 'thought.emotion', evidence_for: 'thought.evidenceFor', evidence_against: 'thought.evidenceAgainst', alternative: 'thought.alternative' };

export function JournalEntryView({ e, lang, onTogglePrivate, onDelete, page }: {
  e: JournalEntry; lang: Lang; onTogglePrivate?: () => void; onDelete?: () => void;
  /** In the person's own journal the day is drawn in the margin, so a row carries the hour only — and their words are set as a page. */
  page?: boolean;
}) {
  const { t } = useT();
  const f = e.fields ?? {};
  return (
    <div className="pad-row">
      <div className="flex flex-wrap items-center gap-2 text-xs text-text-3">
        <span>{page ? fmtTime(e.at, lang) : fmtDateTime(e.at, lang)}</span>
        <Chip tone={e.kind === 'thought' ? 'violet' : e.kind === 'gratitude' ? 'ok' : 'neutral'}>{t(`journal.kind.${e.kind}`)}</Chip>
        {e.mood && <span role="img" className="text-base leading-none" aria-label={t(`mood.${e.mood}`)}>{MOOD[e.mood]}</span>}
        {e.tags.map((tg) => <span key={tg} className="pill bg-panel-3 px-2 py-0.5">{tagLabel(t, tg)}</span>)}
        {/* one control, not a badge saying one thing and a button saying the other: the row used to
            read «Тільки для мене» and, two elements later, «терапевт бачить», and nothing said which
            of the two was the state and which was the offer */}
        <span className="ml-auto flex items-center gap-3">
          {onTogglePrivate ? (
            /* The name says what the control is; `aria-checked` says what it is set to. Without the
               label, the accessible name *was* the state — a reader heard «Тільки для мене, switch,
               off», which is the opposite of the truth about the one entry a person can keep. */
            <button type="button" role="switch" aria-checked={!e.private_entry} onClick={onTogglePrivate}
              aria-label={t('journal.visibility')}
              className="inline-flex items-center gap-1 pill px-2 py-0.5 transition-colors hover:bg-panel-2">
              {e.private_entry && <IconEyeOff size={13} />}
              {e.private_entry ? t('journal.onlyMine') : t('journal.therapistSees')}
            </button>
          ) : e.private_entry && (
            <span className="inline-flex items-center gap-1"><IconEyeOff size={13} />{t('journal.onlyMine')}</span>
          )}
          {onDelete && (
            <button type="button" onClick={onDelete} aria-label={t('common.delete')}
              className="flex h-7 w-7 items-center justify-center pill text-text-3 transition-colors hover:bg-danger-soft hover:text-danger">
              <IconClose size={14} />
            </button>
          )}
        </span>
      </div>
      {e.text && <div className={clsx('mt-1.5 whitespace-pre-wrap', page ? 'font-serif text-[17px] leading-relaxed' : 'text-[15px]', e.kind === 'gratitude' && 'text-success')}>{e.text}</div>}
      {e.kind === 'thought' && (
        <div className="mt-2 grid gap-1.5 rounded-inner bg-panel-2 p-3 text-sm">
          {(['situation', 'thought', 'emotion'] as const).map((k) => f[k] ? <div key={k}><span className="text-xs font-semibold text-text-3">{t(FIELD_KEY[k])}</span><div>{String(f[k])}{k === 'emotion' && f.intensity !== undefined && f.intensity !== '' ? ` · ${f.intensity}/100` : ''}</div></div> : null)}
          {(['evidence_for', 'evidence_against', 'alternative'] as const).map((k) => f[k] ? <div key={k}><span className="text-xs font-semibold text-text-3">{t(FIELD_KEY[k])}</span><div className={k === 'alternative' ? 'font-medium' : ''}>{String(f[k])}</div></div> : null)}
          {f.intensity !== undefined && f.intensity_after !== undefined && f.intensity !== '' && f.intensity_after !== '' && (
            <div className="mt-1 flex items-center gap-2 text-xs"><span className="text-text-3">{t('thought.intensity')}:</span>
              <span className="pill bg-danger-soft px-2 py-0.5 font-semibold text-danger">{t('thought.before')} {String(f.intensity)}</span>
              <span>→</span><span className="pill bg-success-soft px-2 py-0.5 font-semibold text-success">{t('thought.after')} {String(f.intensity_after)}</span></div>
          )}
        </div>
      )}
    </div>
  );
}
