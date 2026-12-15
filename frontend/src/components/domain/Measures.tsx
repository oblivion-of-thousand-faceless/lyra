// Measures (PHQ-9, GAD-7, wellbeing): the entry form (shared with the portal) and the band tone.
import { useState } from 'react';
import { useT } from '@/lib/i18n';
import type { Instrument, Lang } from '@/lib/types';
import { Button } from '@/components/ui/Button';

export const bandTone = (band: string): 'ok' | 'warn' | 'danger' | 'neutral' =>
  band === 'minimal' || band === 'high' ? 'ok' : band === 'mild' || band === 'medium' ? 'warn' : band ? 'danger' : 'neutral';

/** The measure form — shared between the therapist and the portal. */
export function InstrumentForm({ inst, lang, onSubmit, busy }: { inst: Instrument; lang: Lang; onSubmit: (answers: number[]) => void; busy?: boolean }) {
  const { t } = useT();
  const [answers, setAnswers] = useState<(number | null)[]>(() => inst.items.map(() => null));
  const complete = answers.every((a) => a !== null);
  const isScale = inst.options.length === 0;
  return (
    <div className="grid gap-4">
      <p className="m-0 text-sm text-text-2">{inst.intro[lang]}</p>
      {inst.items.map((item, i) => (
        <div key={i} className="rounded-xl border border-line p-3">
          <div className="text-sm font-medium">{i + 1}. {item[lang]}</div>
          <div className={`mt-2 grid gap-1 ${isScale ? 'grid-cols-11' : 'grid-cols-2 sm:grid-cols-4'}`}>
            {(isScale ? Array.from({ length: inst.max_score + 1 }, (_, v) => ({ v, label: String(v) })) : inst.options.map((o, v) => ({ v, label: o[lang] }))).map(({ v, label }) => (
              <button key={v} type="button" onClick={() => setAnswers((a) => a.map((x, k) => (k === i ? v : x)))}
                className={`rounded-lg px-2 py-2 text-xs font-semibold transition-colors ${answers[i] === v ? 'bg-primary text-on-primary' : 'bg-panel-3 text-text-2 hover:bg-line'}`}>{label}</button>
            ))}
          </div>
        </div>
      ))}
      <Button variant="primary" size="lg" disabled={!complete} loading={busy} onClick={() => onSubmit(answers as number[])}>{t('measure.submit')}</Button>
      {!complete && <div className="text-center text-xs text-text-3">{t('measure.answerAll')}</div>}
    </div>
  );
}
