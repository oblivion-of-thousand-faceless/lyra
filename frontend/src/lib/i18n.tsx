// Bilingual without a page reload: the dictionaries are JSON, the language lives in context.
import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react';
import uk from '@/i18n/uk.json';
import en from '@/i18n/en.json';
import { roleKey } from './keys';
import type { Lang } from './types';

const DICT: Record<Lang, Record<string, string>> = { uk, en };
/**
 * Exported: a guard elsewhere read `lang` instead of this and silently undid the person's choice.
 *
 * Split by role, like the zone key beside it. The practice and the portal share an origin, so one
 * key meant a client choosing English in their own portal switched the therapist's cabinet to
 * English in the same browser, and the other way round — two people's settings behind one string.
 */
export const LANG_KEY = roleKey('lyra.lang');
const KEY = LANG_KEY;

export function detectLang(): Lang {
  try {
    const saved = localStorage.getItem(KEY);
    if (saved === 'uk' || saved === 'en') return saved;
  } catch { /* private mode */ }
  return (navigator.language || 'uk').startsWith('en') ? 'en' : 'uk';
}

/**
 * Plural forms. Ukrainian has three (день / дні / днів), English has two, so a key
 * may hold them separated by "|" and `vars.count` (or `vars.n`) picks the right one:
 * "{count} день|{count} дні|{count} днів".
 */
function pickForm(lang: Lang, text: string, n: number): string {
  const forms = text.split('|');
  if (forms.length < 2) return text;
  if (lang === 'en') return forms[n === 1 ? 0 : 1];
  const mod10 = n % 10, mod100 = n % 100;
  if (mod10 === 1 && mod100 !== 11) return forms[0];
  if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) return forms[1] ?? forms[0];
  return forms[2] ?? forms[1] ?? forms[0];
}

export function translate(lang: Lang, key: string, vars?: Record<string, string | number>): string {
  let s = DICT[lang][key] ?? DICT.uk[key] ?? key;
  if (vars) {
    const n = vars.count ?? vars.n ?? vars.days;
    if (typeof n === 'number') s = pickForm(lang, s, n);
    for (const [k, v] of Object.entries(vars)) s = s.replaceAll(`{${k}}`, String(v));
  }
  return s;
}

interface Ctx { lang: Lang; setLang: (l: Lang) => void; t: (key: string, vars?: Record<string, string | number>) => string }
const I18nContext = createContext<Ctx>({ lang: 'uk', setLang: () => {}, t: (k) => k });

export function I18nProvider({ children }: { children: ReactNode }) {
  const [lang, setLangState] = useState<Lang>(detectLang);
  const setLang = useCallback((l: Lang) => {
    setLangState(l);
    try { localStorage.setItem(KEY, l); } catch { /* ignore */ }
    document.documentElement.lang = l;
  }, []);
  const value = useMemo<Ctx>(() => ({ lang, setLang, t: (k, v) => translate(lang, k, v) }), [lang, setLang]);
  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>;
}

export function useT() {
  return useContext(I18nContext);
}

/**
 * An attention reason arrives as a code plus a detail. Some details are structured, because part of
 * the text has to be translated ("air_raid|Kharkiv oblast") while part of it is substituted
 * into the label as a number ("45|2026-07-20"). The parsing lives in a single place.
 */
export function reasonParts(t: (k: string, v?: Record<string, string | number>) => string, code: string, detail: string):
  { label: string; detail: string } {
  const sep = detail.indexOf('|');
  const head = sep < 0 ? '' : detail.slice(0, sep);
  const tail = sep < 0 ? detail : detail.slice(sep + 1);
  if (code === 'no_session' && head) return { label: t('today.reason.no_session', { count: Number(head) }), detail: tail };
  // `Number(head)`: `pickForm` only runs for a number, so passing the string printed all three forms
  // separated by pipes — «3 низький настрій…|3 низькі настрої…|3 низьких настроїв…» on the home screen
  if (code === 'mood_low' && head) return { label: t('today.reason.mood_low', { count: Number(head) }), detail: tail };
  if (code === 'region_event' && head) {
    const kind = t(`attention.event.${head}`);
    return { label: t('today.reason.region_event'), detail: tail ? `${kind} · ${tail}` : kind };
  }
  // "Concerning answer in a measure · phq9" — the code instead of the name; a person needs the name
  if (code === 'measure_risk' || code === 'score_worse') {
    const name = t(`measure.name.${detail}`);
    return { label: t(`today.reason.${code}`), detail: name.startsWith('measure.') ? detail : name };
  }
  return { label: t(`today.reason.${code}`), detail };
}
