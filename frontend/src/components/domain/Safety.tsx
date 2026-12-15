// Safety plan (Stanley-Brown): a read-only view for the client and an editor for the therapist.
import { useState } from 'react';
import { IconHeart, IconPhone } from '@/components/icons/Icons';
import { useT } from '@/lib/i18n';
import { SAFETY_SECTIONS, type SafetyPlan } from '@/lib/types';
import { Button } from '@/components/ui/Button';
import { GrowingTextarea } from '@/components/ui/Field';

/**
 * The safety plan, with the hotlines above it.
 *
 * `hotlines={false}` where the screen already shows them: the portal's «Якщо важко» prints its own list
 * and then rendered this one underneath, so 7333 and 112 appeared twice on a screen somebody reaches on
 * their worst evening — while the file's own comment claimed none of them was on it twice.
 */
export function SafetyPlanView({ plan, hotlines = true }: { plan: SafetyPlan; hotlines?: boolean }) {
  const { t } = useT();
  const filled = SAFETY_SECTIONS.filter((s) => plan.sections[s]?.trim());
  return (
    <div className="grid gap-4">
      {hotlines && (
      <div className="rounded-inner bg-danger-soft pad">
        <div className="flex items-center gap-2 font-bold text-danger"><IconPhone size={16} />{t('portal.safety.hotlines')}</div>
        <div className="mt-2 grid gap-1 text-sm">
          {/* a number that cannot be dialled is not a hotline. On a phone, in this corner, each of
              these is one tap — 103 and 112 used to be plain text inside a <div> */}
          <a href="tel:7333" className="font-semibold hover:underline">{t('portal.safety.lifeline')}</a>
          <div className="flex flex-wrap gap-x-3 gap-y-1">
            <a href="tel:103" className="font-semibold hover:underline">{t('portal.safety.ambulance')}</a>
            <a href="tel:112" className="font-semibold hover:underline">{t('portal.safety.single')}</a>
          </div>
          <div className="text-text-2">{t('portal.safety.tellTherapist')}</div>
        </div>
      </div>
      )}
      {filled.length ? (
        <ol className="m-0 grid list-none gap-3 p-0">
          {filled.map((s, i) => (
            <li key={s} className="flex gap-3">
              <span className="flex h-7 w-7 flex-none items-center justify-center pill bg-primary-soft text-sm font-bold text-primary">{i + 1}</span>
              <div className="min-w-0"><div className="text-[13px] font-semibold text-text-2">{t(`safety.${s}`)}</div><div className="mt-0.5 whitespace-pre-wrap text-[15px]">{plan.sections[s]}</div></div>
            </li>
          ))}
        </ol>
      ) : <div className="flex items-start gap-3 text-sm text-text-2"><IconHeart size={18} className="mt-0.5 flex-none text-text-3" />{t('portal.safety.empty')}</div>}
    </div>
  );
}

export function SafetyPlanEditor({ plan, onSave, busy }: { plan: SafetyPlan; onSave: (s: Record<string, string>) => void; busy: boolean }) {
  const { t } = useT();
  const [v, setV] = useState<Record<string, string>>(() => ({ ...plan.sections }));
  const dirty = SAFETY_SECTIONS.some((s) => (v[s] ?? '') !== (plan.sections[s] ?? ''));
  return (
    <form className="grid" onSubmit={(e) => { e.preventDefault(); onSave(v); }}>
      {/* document fields: a label and text, no borders — the plan reads as prose, not as a questionnaire */}
      {SAFETY_SECTIONS.map((s, i) => (
        <div key={s} className="border-t border-line py-2.5 first:border-t-0">
          <div className="mb-0.5 text-[13px] font-semibold text-text-2">{i + 1}. {t(`safety.${s}`)}</div>
          <GrowingTextarea minRows={1} value={v[s] ?? ''} placeholder="…" aria-label={t(`safety.${s}`)} onChange={(e) => setV({ ...v, [s]: e.target.value })} className="text-[15px]" />
        </div>
      ))}
      <div className="mt-2 flex justify-end"><Button type="submit" variant="primary" loading={busy} disabled={!dirty}>{t('common.save')}</Button></div>
    </form>
  );
}
