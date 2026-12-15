// When it is hard.
//
// Three words that were wrong and why they are gone: «Підтримка» reads as technical support, which is
// exactly how Taras read it and what sent him looking for a way to contact the developers; «турбота
// про себе» he forbade outright; «кризова допомога» he heard as clinical and cold. What is left is a
// plain sentence in the person's own language, and it is the only heading here — the screen used to
// open with a gradient hero carrying the forbidden word at 26px.
//
// The model is Apple's Emergency SOS: everybody knows where it is, nobody is prompted to press it,
// and pressing it takes one tap with no confirmation. Two or three signposts is the limit a person in
// distress can hold (Samaritans), so we never add ours on top of the therapist's own.
import { useT } from '../lib/i18n';
import { Card } from '../components/ui/Card';
import { IconChat, IconHeart } from '../components/icons/Icons';
import { SafetyPlanView } from '../components/domain/Safety';
import type { SafetyPlan } from '../lib/types';

/**
 * Ukraine's own lines: the national emotional-support line, and the emergency number.
 *
 * Three signposts, always: two or three is the limit a person in distress can hold (Samaritans), and
 * they do not depend on any field being filled. This screen is the only place they are printed — the
 * safety plan below is rendered with `hotlines={false}`, because it used to carry its own copy of the
 * same three and a person on their worst evening read 7333 twice. The de-duplication took 103 with it
 * for a while, and the ambulance number was simply missing from the crisis screen.
 */
const LINES = [
  { key: 'lifeline', tel: '7333' },
  { key: 'ambulance', tel: '103' },
  { key: 'emergency', tel: '112' },
];

export function SupportTab({ plan, onWrite }: { plan: SafetyPlan; onWrite: () => void }) {
  const { t } = useT();
  return (
    <div className="stack">
      {/* the corner's own words, at the size of a heading and not of a speech: what is on this screen
          is the data — a number to call and the plan the two of them wrote */}
      <h1 className="m-0 px-1 font-display text-[17px] font-bold leading-tight">{t('portal.tab.support')}</h1>

      <Card className="pad">
        <div className="grid gap-1">
          {LINES.map((l) => (
            <a key={l.key} href={`tel:${l.tel}`}
              className="surface-2 flex items-center gap-3 px-3 py-3 transition-colors hover:bg-panel-2">
              <span className="surface-2 flex h-11 w-11 flex-none items-center justify-center bg-danger-soft text-danger">
                <IconHeart size={20} active />
              </span>
              <span className="min-w-0 flex-1">
                <span className="block font-semibold">{t(`portal.support.${l.key}`)}</span>
                <span className="block font-display text-[15px] font-bold tabular-nums text-text-2">{l.tel}</span>
              </span>
            </a>
          ))}
          <button onClick={onWrite}
            className="surface-2 flex items-center gap-3 px-3 py-3 text-left transition-colors hover:bg-panel-2">
            <span className="surface-2 flex h-11 w-11 flex-none items-center justify-center bg-primary-soft text-primary">
              <IconChat size={20} />
            </span>
            <span className="min-w-0 flex-1 font-semibold">{t('portal.support.write')}</span>
          </button>
        </div>
      </Card>

      {/* this screen has already printed the lines above; the plan carries only what the two of them wrote */}
      <SafetyPlanView plan={plan} hotlines={false} />
    </div>
  );
}
