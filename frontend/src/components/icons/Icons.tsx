// LYRA's own icons.
//
// The portal used to be drawn with a general-purpose icon library: even weight, even geometry, the
// same marks every other product uses. Taras called them dry 2D icons, and he is right — a library
// icon says "an icon goes here", it does not say anything about this product.
//
// These are drawn on one skeleton: a 24 box, a 20 live area, round caps and joins, one corner radius,
// and at most three strokes plus one wash. The wash is a second filled path that flows in when the
// icon becomes active — the duotone fill that makes a tab feel pressed rather than merely coloured.
//
// The stroke follows the size. A single fixed weight looked right at 20px and then carried the same
// two pixels at 15px, where it is 16% of the live area instead of 7% — the mark turns into a blot.
// `vector-effect` was worse than useless here: it *prevented* the stroke from scaling, which is the
// opposite of an optical weight system.
//
// Everything takes its colour from `currentColor`, so a skin repaints them for free.
import { clsx } from 'clsx';
import type { ReactNode } from 'react';

export type IconProps = { size?: number; active?: boolean; className?: string };

/** The weight a mark of this size wants, in the 24-unit box it is drawn in. */
function weight(size: number) {
  const px = size >= 20 ? 2 : size >= 16 ? 1.75 : 1.5;
  return (px * 24) / size;
}

function Mark({ size = 20, active, className, children }: IconProps & { children: ReactNode }) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} fill="none" aria-hidden="true"
      strokeWidth={weight(size)}
      className={clsx('lyra-icon', active && 'is-active', className)}>
      {children}
    </svg>
  );
}

// stroke width is inherited from the <svg>, so one number governs every path of one mark
const ink = {
  className: 'ink',
  strokeLinecap: 'round' as const,
  strokeLinejoin: 'round' as const,
};

/** The day, beginning: a sun just over the horizon. Three rays, not five — at 20px five is noise. */
export function IconToday(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M7.4 17a4.6 4.6 0 0 1 9.2 0z" />
      <path {...ink} d="M4 17h16" />
      <path {...ink} d="M7.4 17a4.6 4.6 0 0 1 9.2 0" />
      <path {...ink} d="M12 5v2M6 8l1.4 1.4M18 8l-1.4 1.4" />
    </Mark>
  );
}

/**
 * The check-in before it holds a value: a dial whose needle rests in the middle. A face here would
 * already be an answer, and the placeholder it replaced — a middot in a grey circle — read as a
 * rendering fault rather than as an invitation.
 */
export function IconMood(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M4 16a8 8 0 0 1 16 0z" />
      <path {...ink} d="M4 16a8 8 0 0 1 16 0" />
      <path {...ink} d="M12 16V9.2" />
      <path {...ink} d="M6.6 10.6 7.7 11.7M17.4 10.6l-1.1 1.1" />
    </Mark>
  );
}

/** Kept from the therapist: an eye with the line through it, drawn on the same skeleton as the rest. */
export function IconEyeOff(p: IconProps) {
  return (
    <Mark {...p}>
      <path {...ink} d="M4 12s3.2-5.4 8-5.4c1.3 0 2.5.4 3.5 1M20 12s-3.2 5.4-8 5.4c-1.3 0-2.5-.4-3.5-1" />
      <path {...ink} d="M9.9 9.9a3 3 0 0 0 4.2 4.2" />
      <path {...ink} d="M4.6 4.6l14.8 14.8" />
    </Mark>
  );
}

/** The conversation: a bubble that leans, because a straight one is every other product's bubble. */
export function IconChat(p: IconProps) {
  return (
    <Mark {...p}>
      {/* the wash is the lower half of the bubble, not the whole of it: filling the outline turned the
          two lines inside into a blot instead of a duotone */}
      <path className="wash" d="M4.4 11h15.2v2.2A2.6 2.6 0 0 1 17 15.8h-6.3l-4 2.9a.6.6 0 0 1-.95-.5v-2.6A2.6 2.6 0 0 1 4.4 13.2z" />
      <path {...ink} d="M4.4 7.6A2.6 2.6 0 0 1 7 5h10a2.6 2.6 0 0 1 2.6 2.6v5.6A2.6 2.6 0 0 1 17 15.8h-6.3l-4 2.9a.6.6 0 0 1-.95-.5v-2.6a2.6 2.6 0 0 1-1.35-2.3z" />
      <path {...ink} d="M8.4 9.4h7.2M8.4 12.2h4.6" />
    </Mark>
  );
}

/** Sending: a paper plane that leans the way the bubble does, with its fold drawn rather than implied. */
export function IconSend(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M20.4 12 4.2 5.2 6.6 12l-2.4 6.8z" />
      <path {...ink} d="M20.4 12 4.2 5.2 6.6 12l-2.4 6.8z" />
      <path {...ink} d="M6.6 12h7.2" />
    </Mark>
  );
}

/** A number to call. */
export function IconPhone(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M6.2 4.4h3l1.4 3.6-1.9 1.6a10 10 0 0 0 5.7 5.7l1.6-1.9 3.6 1.4v3a1.6 1.6 0 0 1-1.7 1.6C11.4 18.9 5.1 12.6 4.6 6.1A1.6 1.6 0 0 1 6.2 4.4z" />
      <path {...ink} d="M6.2 4.4h3l1.4 3.6-1.9 1.6a10 10 0 0 0 5.7 5.7l1.6-1.9 3.6 1.4v3a1.6 1.6 0 0 1-1.7 1.6C11.4 18.9 5.1 12.6 4.6 6.1A1.6 1.6 0 0 1 6.2 4.4z" />
    </Mark>
  );
}

/** The journal: a page with a turned corner and two written lines. */
export function IconJournal(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M6.6 3.8h6.6L18.4 9v10.4a1 1 0 0 1-1 1H6.6a1 1 0 0 1-1-1V4.8a1 1 0 0 1 1-1z" />
      <path {...ink} d="M6.6 3.8h6.6L18.4 9v10.4a1 1 0 0 1-1 1H6.6a1 1 0 0 1-1-1V4.8a1 1 0 0 1 1-1z" />
      <path {...ink} d="M13.2 3.8V9h5.2" />
      <path {...ink} d="M8.6 13h6M8.6 16.3h3.8" />
    </Mark>
  );
}

/** The schedule: a month with one day marked. */
export function IconSessions(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M4.6 7a1.9 1.9 0 0 1 1.9-1.9h11a1.9 1.9 0 0 1 1.9 1.9v11a1.9 1.9 0 0 1-1.9 1.9h-11A1.9 1.9 0 0 1 4.6 18z" />
      <path {...ink} d="M4.6 7a1.9 1.9 0 0 1 1.9-1.9h11a1.9 1.9 0 0 1 1.9 1.9v11a1.9 1.9 0 0 1-1.9 1.9h-11A1.9 1.9 0 0 1 4.6 18z" />
      <path {...ink} d="M4.6 10h14.8M8.7 3.4v3.2M15.3 3.4v3.2" />
      <circle className="dot" cx="12" cy="14.6" r="1.7" />
    </Mark>
  );
}

/**
 * A connected method: the north star. The enclosing circle is gone — its concave inner curves were
 * two-pixel features fighting a two-pixel stroke, and at 20px the whole thing read as a blurred
 * diamond. One convex star, and a small companion for the sky it stands in.
 */
export function IconApp(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M11 3.6 13.1 9l5.4 2.1-5.4 2.1L11 18.6 8.9 13.2 3.5 11.1 8.9 9z" />
      <path {...ink} d="M11 3.6 13.1 9l5.4 2.1-5.4 2.1L11 18.6 8.9 13.2 3.5 11.1 8.9 9z" />
      <path {...ink} d="M18.2 16.4l.7 1.7 1.7.7-1.7.7-.7 1.7-.7-1.7-1.7-.7 1.7-.7z" />
    </Mark>
  );
}

/** When it is hard: a heart, and nothing that looks like a siren. */
export function IconHeart(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M12 20s-6.4-3.9-6.4-8.4a3.6 3.6 0 0 1 6.4-2.2 3.6 3.6 0 0 1 6.4 2.2C18.4 16.1 12 20 12 20z" />
      <path {...ink} d="M12 20s-6.4-3.9-6.4-8.4a3.6 3.6 0 0 1 6.4-2.2 3.6 3.6 0 0 1 6.4 2.2C18.4 16.1 12 20 12 20z" />
    </Mark>
  );
}

/** The look of the place: two tracks with a knob each, not a cog. */
export function IconLook(p: IconProps) {
  return (
    <Mark {...p}>
      <path {...ink} d="M3.8 8.4h7.4M16.6 8.4h3.6M3.8 15.6h3.6M13 15.6h7.2" />
      <circle {...ink} cx="14" cy="8.4" r="2.4" />
      <circle {...ink} cx="10.4" cy="15.6" r="2.4" />
    </Mark>
  );
}

/** Reporting something broken: a small flag, not a bug and not a second speech bubble. */
export function IconFlag(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M6.4 4.6h10.9l-2 3.7 2 3.7H6.4z" />
      <path {...ink} d="M6.4 20.4V4M6.4 4.6h10.9l-2 3.7 2 3.7H6.4" />
    </Mark>
  );
}

/** The people this person works with: two heads, one slightly behind the other. */
export function IconPeople(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M4.4 19.2c0-2.9 2.4-5.2 5.4-5.2s5.4 2.3 5.4 5.2z" />
      <circle {...ink} cx="9.8" cy="8.4" r="3.4" />
      <path {...ink} d="M4.4 19.2c0-2.9 2.4-5.2 5.4-5.2s5.4 2.3 5.4 5.2" />
      <path {...ink} d="M15.6 5.4a3.4 3.4 0 0 1 0 6M17 14.4c1.7.7 2.8 2.3 2.8 4.2" />
    </Mark>
  );
}

/** Language. */
export function IconGlobe(p: IconProps) {
  return (
    <Mark {...p}>
      <circle {...ink} cx="12" cy="12" r="8.4" />
      <path {...ink} d="M3.7 12h16.6" />
      <path {...ink} d="M12 3.6c2.4 2.5 2.4 14.3 0 16.8M12 3.6c-2.4 2.5-2.4 14.3 0 16.8" />
    </Mark>
  );
}

/** Taking your own copy away. */
export function IconDownload(p: IconProps) {
  return (
    <Mark {...p}>
      <path {...ink} d="M12 3.8v10M8 10.2l4 3.8 4-3.8M4.8 19.4h14.4" />
    </Mark>
  );
}

/** A section that opens. */
export function IconChevron({ size = 20, className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} fill="none" aria-hidden="true" strokeWidth={weight(size)} className={clsx('lyra-icon', className)}>
      <path {...ink} d="M8.6 10.4 12 13.8l3.4-3.4" />
    </svg>
  );
}

/** Adding something of your own. */
export function IconPlus({ size = 20, className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} fill="none" aria-hidden="true" strokeWidth={weight(size)} className={clsx('lyra-icon', className)}>
      <path {...ink} d="M12 5.6v12.8M5.6 12h12.8" />
    </svg>
  );
}

/** Done. */
export function IconCheck({ size = 20, className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} fill="none" aria-hidden="true" strokeWidth={weight(size)} className={clsx('lyra-icon', className)}>
      <path {...ink} d="m5.4 12.4 4.3 4.3L18.7 7.4" />
    </svg>
  );
}

/** Leaving for somewhere that is not us. */
export function IconOut({ size = 20, className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} fill="none" aria-hidden="true" strokeWidth={weight(size)} className={clsx('lyra-icon', className)}>
      <path {...ink} d="M14.2 4.6h5.2v5.2M19.4 4.6 11.6 12.4" />
      <path {...ink} d="M17.4 14.2v4a1.6 1.6 0 0 1-1.6 1.6H6a1.6 1.6 0 0 1-1.6-1.6V8.4A1.6 1.6 0 0 1 6 6.8h4" />
    </svg>
  );
}

/**
 * A file the therapist left for you. Deliberately not the journal's page with the turned corner: the
 * two silhouettes were identical at 20px, differing only by lines that disappear at that size.
 */
export function IconFile({ size = 20, className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} fill="none" aria-hidden="true" strokeWidth={weight(size)} className={clsx('lyra-icon', className)}>
      <path {...ink} d="M4.6 7.2a1.6 1.6 0 0 1 1.6-1.6h3.1l1.7 2h7.4a1.6 1.6 0 0 1 1.6 1.6v8.6a1.6 1.6 0 0 1-1.6 1.6H6.2a1.6 1.6 0 0 1-1.6-1.6z" />
    </svg>
  );
}

/** Closing: our own cross, so a library mark never sits beside one of ours on the same screen. */
export function IconClose({ size = 20, className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} fill="none" aria-hidden="true" strokeWidth={weight(size)} className={clsx('lyra-icon', className)}>
      <path {...ink} d="M6.6 6.6 17.4 17.4M17.4 6.6 6.6 17.4" />
    </svg>
  );
}

/** A questionnaire that was sent. */
export function IconAsk({ size = 20, className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} fill="none" aria-hidden="true" strokeWidth={weight(size)} className={clsx('lyra-icon', className)}>
      <path {...ink} d="M9.3 9.2a2.8 2.8 0 1 1 3.6 2.7c-.6.2-.9.7-.9 1.3v.7" />
      <circle className="dot" cx="12" cy="17.4" r="1.4" />
      <circle {...ink} cx="12" cy="12" r="8.4" />
    </svg>
  );
}

/** Going back to where you were. */
export function IconBack({ size = 20, className }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} fill="none" aria-hidden="true" strokeWidth={weight(size)} className={clsx('lyra-icon', className)}>
      <path {...ink} d="M13.6 6.4 8 12l5.6 5.6" />
    </svg>
  );
}

/** What has been put away. */
export function IconArchive(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M5.4 9.4h13.2v9.2a1.4 1.4 0 0 1-1.4 1.4H6.8a1.4 1.4 0 0 1-1.4-1.4z" />
      <path {...ink} d="M4.2 5.4h15.6v4H4.2zM5.4 9.4h13.2v9.2a1.4 1.4 0 0 1-1.4 1.4H6.8a1.4 1.4 0 0 1-1.4-1.4z" />
      <path {...ink} d="M10 13h4" />
    </Mark>
  );
}

/** Kept: a ribbon laid into a book. Not a heart — the heart in this product is the corner for a hard evening. */
export function IconKeep(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M7 4.5h10v15l-5-3.6-5 3.6z" />
      <path {...ink} d="M7 4.5h10v15l-5-3.6-5 3.6z" />
    </Mark>
  );
}

/** Writing: a nib on its line. */
export function IconPen(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M14.5 5.5l4 4L9 19H5v-4z" />
      <path {...ink} d="M14.5 5.5l4 4L9 19H5v-4z" />
      <path {...ink} d="M13 19h6" />
    </Mark>
  );
}

/**
 * What the skin is of, as a mark beside the product's name: a fir, a crescent, a paw, a bolt. A skin
 * is a small world, and a world has an emblem — the wordmark alone looked the same in all of them.
 */
export function IconSkin({ skin, ...p }: IconProps & { skin: string }) {
  if (skin === 'forest') return (
    <Mark {...p}>
      <path className="wash" d="M12 3.5l4.2 5.6h-2.4l3.4 4.6h-2.6l3 4.3H6.4l3-4.3H6.8l3.4-4.6H7.8z" />
      <path {...ink} d="M12 3.5l4.2 5.6h-2.4l3.4 4.6h-2.6l3 4.3H6.4l3-4.3H6.8l3.4-4.6H7.8z" />
      <path {...ink} d="M12 18v2.8" />
    </Mark>
  );
  if (skin === 'night') return (
    <Mark {...p}>
      <path className="wash" d="M18.6 14.6A7.4 7.4 0 0 1 9.4 5.4a7.4 7.4 0 1 0 9.2 9.2z" />
      <path {...ink} d="M18.6 14.6A7.4 7.4 0 0 1 9.4 5.4a7.4 7.4 0 1 0 9.2 9.2z" />
      <path {...ink} d="M16.5 5.2v2.4M15.3 6.4h2.4" />
    </Mark>
  );
  if (skin === 'paws') return (
    <Mark {...p}>
      <path className="wash" d="M12 12.2c2.6 0 4.6 2.1 4.6 4.2 0 1.6-1.4 2.4-2.6 2.1-.8-.2-1.2-.5-2-.5s-1.2.3-2 .5c-1.2.3-2.6-.5-2.6-2.1 0-2.1 2-4.2 4.6-4.2z" />
      <path {...ink} d="M12 12.2c2.6 0 4.6 2.1 4.6 4.2 0 1.6-1.4 2.4-2.6 2.1-.8-.2-1.2-.5-2-.5s-1.2.3-2 .5c-1.2.3-2.6-.5-2.6-2.1 0-2.1 2-4.2 4.6-4.2z" />
      <path {...ink} d="M6.2 10.2v1M9.6 6.4v1.2M14.4 6.4v1.2M17.8 10.2v1" />
    </Mark>
  );
  if (skin === 'cyber') return (
    <Mark {...p}>
      <path className="wash" d="M13.4 3.6L6.4 13.2h4.8l-1 7.2 7.4-10h-5z" />
      <path {...ink} d="M13.4 3.6L6.4 13.2h4.8l-1 7.2 7.4-10h-5z" />
    </Mark>
  );
  if (skin === 'autumn' || skin === 'spring' || skin === 'summer') return (
    // a leaf: turning in autumn, new in spring, full in summer — the colour says which
    <Mark {...p}>
      <path className="wash" d="M12 3.6c5 3.4 6.6 8 0 16.8-6.6-8.8-5-13.4 0-16.8z" />
      <path {...ink} d="M12 3.6c5 3.4 6.6 8 0 16.8-6.6-8.8-5-13.4 0-16.8z" />
      <path {...ink} d="M12 7.5v12.9M12 12l3-2.2M12 15l-3-2.2" />
    </Mark>
  );
  if (skin === 'winter') return (
    <Mark {...p}>
      <path {...ink} d="M12 3.5v17M4.6 7.8l14.8 8.4M19.4 7.8L4.6 16.2" />
      <path {...ink} d="M12 6.4l-1.8-1.6M12 6.4l1.8-1.6M12 17.6l-1.8 1.6M12 17.6l1.8 1.6" />
    </Mark>
  );
  return null;
}

/** Tasks: a list with one line ticked. */
export function IconTasks(p: IconProps) {
  return (
    <Mark {...p}>
      <path className="wash" d="M4.5 5.2h6v6h-6z" />
      <path {...ink} d="M5.4 8l1.8 1.8L10.8 6" />
      <path {...ink} d="M13.5 8h6M13.5 16h6" />
      <path {...ink} d="M4.5 13.2h6v6h-6z" />
    </Mark>
  );
}

/** More places than the bar holds: three dots. */
export function IconMore(p: IconProps) {
  return (
    <Mark {...p}>
      <path {...ink} d="M6 12h.01M12 12h.01M18 12h.01" strokeWidth={3.2} />
    </Mark>
  );
}
