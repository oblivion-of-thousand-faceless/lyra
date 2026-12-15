import { format, formatDistanceToNowStrict, parseISO } from 'date-fns';
import { uk as ukLocale, enGB } from 'date-fns/locale';
import type { Lang } from './types';
import { dayInZone, inZone } from './tz';

const loc = (lang: Lang) => (lang === 'uk' ? ukLocale : enGB);

/**
 * A date string (`yyyy-MM-dd`) no longer carries a time zone, but an instant does, and it has
 * to be shown in the therapist's zone: a 14:00 appointment must not slide to 13:00 from Madrid.
 */
function at(iso: string): Date {
  return iso.length === 10 ? parseISO(iso) : inZone(new Date(iso));
}

export function fmtDate(iso: string | null | undefined, lang: Lang, pattern = 'd MMM'): string {
  if (!iso) return '';
  return format(at(iso), pattern, { locale: loc(lang) });
}

export function fmtDateTime(iso: string | null | undefined, lang: Lang): string {
  if (!iso) return '';
  return format(at(iso), 'd MMM, HH:mm', { locale: loc(lang) });
}

export function fmtTime(iso: string, lang: Lang): string {
  return format(at(iso), 'HH:mm', { locale: loc(lang) });
}

/** "today / yesterday / tomorrow / 12 Sep" — the comparison happens in the therapist's zone too. */
export function fmtRelativeDay(iso: string | null | undefined, lang: Lang, t: (k: string) => string): string {
  if (!iso) return '';
  const day = iso.length === 10 ? iso : dayInZone(new Date(iso));
  const shift = (n: number) => {
    const d = new Date(`${dayInZone()}T00:00:00`);
    d.setDate(d.getDate() + n);
    return format(d, 'yyyy-MM-dd');
  };
  if (day === shift(0)) return t('common.today');
  if (day === shift(-1)) return t('common.yesterday');
  if (day === shift(1)) return t('common.tomorrow');
  return format(at(iso), 'd MMM', { locale: loc(lang) });
}

export function fmtAgo(iso: string, lang: Lang): string {
  return formatDistanceToNowStrict(new Date(iso), { locale: loc(lang), addSuffix: true });
}

export function fmtMoney(amount: number | null | undefined, currency = 'UAH', lang: Lang = 'uk'): string {
  if (amount === null || amount === undefined) return '';
  try {
    return new Intl.NumberFormat(lang === 'uk' ? 'uk-UA' : 'en-GB', { style: 'currency', currency, maximumFractionDigits: 0 }).format(amount);
  } catch {
    return `${amount} ${currency}`;
  }
}

export const todayISO = () => dayInZone();

export function initials(name: string): string {
  return name.trim().split(/\s+/).slice(0, 2).map((w) => w[0]?.toUpperCase() ?? '').join('');
}

/** A stable avatar color derived from the name — so a client is recognizable in lists without a photo. */
export function hue(name: string): number {
  let h = 0;
  for (const ch of name) h = (h * 31 + ch.charCodeAt(0)) % 360;
  return h;
}

/**
 * The short name of an ISO weekday (1 = Monday … 7 = Sunday).
 *
 * `weekday.short.*` is 0-based and Monday-first, which is what a week strip wants and what every caller
 * in the portal passes. The working-days control in Settings passed ISO days straight in, so every chip
 * was labelled with the next day: Monday read «вт», Friday read «сб», «пн» never appeared at all — and a
 * therapist who unticked the chip labelled «сб» cancelled their Fridays. The conversion belongs here,
 * once, with a name, instead of `(d + 6) % 7` written out at each call site.
 */
export function weekdayShort(t: (key: string) => string, isoDay: number): string {
  return t(`weekday.short.${(isoDay + 6) % 7}`);
}

/** A file's size in words a person reads. `(bytes/1024).toFixed(0)` called a 27-byte file «0 KB». */
export function fmtBytes(bytes: number, lang: Lang = 'uk'): string {
  // the units are words too: «27 B» in a Ukrainian-first product is a stray English letter
  const [b, kb, mb] = lang === 'en' ? ['B', 'KB', 'MB'] : ['Б', 'КБ', 'МБ'];
  if (bytes < 1024) return `${bytes} ${b}`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(bytes < 10 * 1024 ? 1 : 0)} ${kb}`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} ${mb}`;
}
