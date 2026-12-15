// The mood check-in, quiet until it is touched.
//
// It used to greet the person with "Доброго ранку, Ніно, як ти сьогодні?" and five large faces — a
// demand, every day, before anything else on the screen. Taras called it horrible and he is right: a
// person who comes here for two minutes is being interrogated. So at rest this is one row of *data*
// ("last check-in: Tuesday evening") with a single control, and everything else appears only after a
// tap — progressive disclosure, most-important-control-only (NN/g).
//
// The control is a native range input: keyboard and VoiceOver come for free, the track is 44px tall,
// and the value is spoken as a word, never as a number. Emoji sit at the poles as illustration and are
// never the value — people disagree about the sentiment of the same emoji rendering a quarter of the
// time (Miller et al., ICWSM 2016). The scale stays 1–5, the one the therapist's attention rules and
// the cabinet already read; the reason the old chart said nothing was that the drawing was being
// magnified, not that the scale had five stops.
import { useEffect, useRef, useState } from 'react';
import { flushSync } from 'react-dom';
import { clsx } from 'clsx';
import { useT } from '../lib/i18n';
import { fmtDate } from '../lib/format';
import { dayInZone } from '../lib/tz';
import { Button } from '../components/ui/Button';
import { Textarea } from '../components/ui/Field';
import { IconMood } from '../components/icons/Icons';
import { MOOD, TAGS, tagLabel } from '../components/domain/Journal';
import { ambientBurst } from './ambient/Ambient';
import { call, usePortal } from './api';

/** How long "Saved · Undo" stays on screen. Nielsen's emergency exit, not a toast that races the eye. */
const UNDO_MS = 8000;
/** At or below this, and only here, the portal offers help without being asked. */
const LOW = 2;

export function CheckinRow() {
  const { t, lang } = useT();
  const { data, reload, openSafety, today } = usePortal();
  const [open, setOpen] = useState(false);
  const [mood, setMood] = useState(3);
  const [tags, setTags] = useState<string[]>([]);
  const [note, setNote] = useState('');
  const [noting, setNoting] = useState(false);
  const [busy, setBusy] = useState(false);
  const [undo, setUndo] = useState<number | null>(null);
  const [offer, setOffer] = useState(false);
  const timer = useRef(0);
  // The undo button unmounts when it is pressed, and focus fell to <body>: a keyboard reader was
  // returned to the top of the document and had to tab back through the shell. The successor is
  // rendered in the other branch of the same ternary, so it does not exist yet at the moment of the
  // click — `flushSync` mounts it first and then there is something to hand the focus to. Without it
  // the ref was null and the line did nothing at all.
  const back = useRef<HTMLButtonElement>(null);

  // the day is the one the rest of the portal counts in — `queueLeft`, the mood tint and the journal
  // calendar all use `dayInZone`, and when this one disagreed the header said "лишилось 1" directly
  // above a row that said the day was already marked
  const todays = [...data.checkins].reverse().find((c) => dayInZone(new Date(c.at)) === today);
  const last = data.checkins.at(-1);

  useEffect(() => () => window.clearTimeout(timer.current), []);

  const start = () => {
    setMood(todays?.mood ?? 3);
    setTags(todays?.tags ?? []);
    setNote(todays?.note ?? '');
    setNoting(!!todays?.note);
    setOpen(true);
  };
  const close = () => { setOpen(false); setNoting(false); };

  const save = async () => {
    setBusy(true);
    try {
      const saved = await call<{ id: number }>('POST', '/checkins', { mood, note, tags });
      // the ground answers from where the hand was — before the form that held the button is gone
      ambientBurst(document.activeElement);
      close();
      // the only place in the portal where help is offered rather than waited for. It is a sentence
      // and a button, never a banner, and it does not come back on its own.
      setOffer(mood <= LOW);
      setUndo(saved?.id ?? null);
      window.clearTimeout(timer.current);
      timer.current = window.setTimeout(() => setUndo(null), UNDO_MS);
      await reload();
    } catch { /* keep the form as it is */ }
    setBusy(false);
  };
  const drop = async (id: number) => {
    setUndo(null);
    try { await call('DELETE', `/checkins/${id}`); } catch { /* the row stays; nothing is lost */ }
    await reload();
  };

  // at rest: a line of data and one control. No question, no faces.
  if (!open) {
    return (
      <div className="pad-row">
        {offer && (
          <div className="slide-up mb-3 flex flex-wrap items-center gap-x-3 gap-y-1.5 rounded-[var(--r-inner)] bg-danger-soft px-3.5 py-2.5">
            <span className="min-w-0 flex-1 text-[14px] text-text-2">{t('portal.lowOffer')}</span>
            <Button variant="ghost" onClick={() => { setOffer(false); openSafety(); }}>{t('portal.tab.support')}</Button>
            <button type="button" onClick={() => setOffer(false)} aria-label={t('common.close')}
              className="text-[13px] font-semibold text-text-3 hover:text-text-2">{t('common.close')}</button>
          </div>
        )}
        <div className="flex min-w-0 items-center gap-3">
          <span aria-hidden className={clsx('flex h-9 w-9 flex-none items-center justify-center pill text-[17px]',
            todays ? 'bg-primary-soft' : 'bg-panel-2 text-text-3')}>
            {todays ? MOOD[todays.mood] : <IconMood size={19} />}
          </span>
          <span className="min-w-0 flex-1">
            <span className="block truncate text-[15px] font-semibold">
              {todays ? `${t('portal.moodToday')}: ${t(`mood.${todays.mood}`)}` : t('portal.checkin.do')}
            </span>
            <span className="block truncate text-[13px] text-text-3">
              {todays
                ? [todays.tags.map((x) => tagLabel(t, x)).join(' · '), todays.note].filter(Boolean).join(' · ') || t('portal.checkin.today')
                : last ? t('portal.checkin.last', { when: fmtDate(last.at, lang, 'EEEE, d MMM') }) : t('portal.checkin.never')}
            </span>
          </span>
          {undo !== null
            ? <button type="button" onClick={() => { flushSync(() => drop(undo)); back.current?.focus(); }}
                className="flex h-9 flex-none items-center pill px-3 text-[13px] font-semibold text-primary hover:bg-panel-2">{t('portal.undo')}</button>
            : <Button ref={back} variant={todays ? 'ghost' : 'accent'} onClick={start}>{todays ? t('portal.change') : t('portal.checkin.open')}</Button>}
        </div>
      </div>
    );
  }

  // opened: step one is the only required one, and it is one gesture
  return (
    <div className="slide-up pad-row">
      <MoodScale value={mood} onChange={setMood} />

      <div className="mt-4 flex flex-wrap gap-1.5">
        {TAGS.slice(0, 8).map((tg) => (
          <button key={tg} type="button" onClick={() => setTags(tags.includes(tg) ? tags.filter((x) => x !== tg) : [...tags, tg])}
            aria-pressed={tags.includes(tg)}
            className={clsx('h-9 pill px-3.5 text-[13px] font-semibold transition-colors',
              tags.includes(tg) ? 'bg-cta text-cta-ink' : 'bg-panel-2 text-text-2 hover:bg-panel-3')}>
            {t(`tag.${tg}`)}
          </button>
        ))}
      </div>

      {/* a text field never appears by itself: it is the one thing that makes a check-in feel like homework */}
      {noting
        ? <Textarea rows={2} className="mt-3" value={note} onChange={(e) => setNote(e.target.value)} placeholder={t('portal.moodNote')} autoFocus />
        : <button type="button" onClick={() => setNoting(true)} className="mt-3 flex h-9 items-center pill px-3 text-[13px] font-semibold text-text-2 hover:bg-panel-2">+ {t('portal.checkin.addNote')}</button>}

      <div className="mt-4 flex flex-wrap gap-2">
        <Button variant="primary" size="lg" onClick={save} loading={busy}>{t('portal.moodSend')}</Button>
        <Button variant="ghost" size="lg" onClick={close}>{t('common.cancel')}</Button>
      </div>
    </div>
  );
}

/**
 * The scale itself.
 *
 * A native input, so the keyboard, the screen reader and the platform's own touch handling all work;
 * the label sits above the thumb, where the finger is not, and says a word rather than a number.
 *
 * There was a WebGL field behind this track for a while — a hand-written shader with a pointer
 * uniform, which was the right instinct about *where* craft belongs and the wrong thing to build. A
 * four-octave noise field inside a ten-pixel strip, half of it under a thirty-two-pixel thumb, is not
 * visible; and mixing the night skin's yellow against its blue produced grey, so the one place the
 * product tried to be beautiful was the one place it contradicted its own palette. What a control
 * like this actually needs is that every step feel like moving something: the track is painted from
 * the hard end to the good one, the thumb springs into its new stop, and the word crossfades with it.
 */
export function MoodScale({ value, onChange }: { value: number; onChange: (v: number) => void }) {
  const { t } = useT();
  // the thumb sits at half a step in from each end, exactly where a native range puts it, so the
  // notches and the painted fill line up with it instead of being sixteen pixels out at both ends
  const THUMB = 32;
  const pct = ((value - 1) / 4) * 100;
  return (
    <div className="max-w-[440px]">
      <div className="flex items-end justify-between gap-2">
        <div className="min-w-0">
          <div className="text-[13px] text-text-3">{t('portal.mood')}</div>
          <div key={value} className="mood-word font-display text-[22px] font-extrabold leading-tight">{t(`mood.${value}`)}</div>
        </div>
        <span key={`e${value}`} aria-hidden className="mood-word flex-none text-[26px] leading-none">{MOOD[value]}</span>
      </div>
      <div className="relative mt-3 h-11">
        {/* the track runs from the hard end to the good one and is filled only as far as the thumb;
            the gutter is half a thumb wide at each end, which is where a native range actually puts
            its centre — without it the notches and the fill are sixteen pixels out at both ends */}
        <div aria-hidden className="pointer-events-none absolute inset-y-0 flex items-center"
          style={{ left: THUMB / 2, right: THUMB / 2 }}>
          <div className="relative h-2.5 w-full overflow-hidden pill bg-panel-3">
            <div className="h-full pill transition-[width] duration-200 ease-[cubic-bezier(.2,.9,.2,1)]"
              style={{ width: `${pct}%`, background: 'linear-gradient(90deg, var(--warning), var(--primary))' }} />
            <div className="absolute inset-0 flex items-center justify-between">
              {[1, 2, 3, 4, 5].map((m) => <span key={m} className="h-1 w-1 pill bg-panel/70" />)}
            </div>
          </div>
        </div>
        <input type="range" min={1} max={5} step={1} value={value}
          onChange={(e) => onChange(Number(e.target.value))}
          aria-label={t('portal.mood')} aria-valuetext={t(`mood.${value}`)}
          className="mood-range absolute inset-0 h-11 w-full appearance-none bg-transparent" />
      </div>
      <div className="flex justify-between text-[12px] text-text-3">
        <span>{t('mood.1')}</span><span>{t('mood.5')}</span>
      </div>
    </div>
  );
}
