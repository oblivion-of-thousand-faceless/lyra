// The top of the day: who is here, what part of the day it is, the one thing worth knowing — and a
// line to carry. It stands directly on the living ground, with no card under it: this is the one part
// of the portal that is a place rather than a panel.
//
// What it is not: a question. An earlier version opened the day with «Як ти зараз?» and five large
// faces, and Taras called it an interrogation. The check-in is a quiet row in the queue underneath;
// what greets a person is their own name and something good.
import { useEffect, useRef, useState } from 'react';
import { clsx } from 'clsx';
import { useT } from '../lib/i18n';
import { fmtDate, fmtRelativeDay, fmtTime } from '../lib/format';
import { dayInZone, inZone, useMinute } from '../lib/tz';
import { Dialog } from '../components/ui/Dialog';
import { IconClose, IconKeep, IconPen } from '../components/icons/Icons';
import { ambientBurst } from './ambient/Ambient';
import { call, usePortal, type Portal, type Quote } from './api';

export function Hero({ goTo }: { goTo: (tab: string) => void }) {
  const { t, lang } = useT();
  const { data, today } = usePortal();
  useMinute();
  // the hour of the same clock the date underneath is read from: «Добрий вечір» over tomorrow's date is
  // what a browser in another zone used to show
  const hour = inZone(new Date()).getHours();
  const greeting = t(hour < 5 ? 'portal.greeting.night' : hour < 12 ? 'portal.greeting.morning'
    : hour < 18 ? 'portal.greeting.day' : 'portal.greeting.evening');
  const line = contextLine(data, today, t, lang);

  return (
    <header data-ambient-clear className="grid content-start gap-3 px-1">
      <div className="label text-[13px] font-semibold text-text-2">{fmtDate(today, lang, 'EEEE, d MMMM')}</div>
      <h1 className="t-display m-0">
        {greeting},<br className="hidden xl:block" /> {data.client_name.split(' ')[0]}
      </h1>
      {line && (
        <button type="button" onClick={() => goTo(line.to)}
          className="group mt-1 flex items-baseline gap-2.5 justify-self-start text-left text-[17px] text-text-2 transition-colors hover:text-text xl:text-[19px]">
          <span aria-hidden className="h-2 w-2 flex-none -translate-y-[2px] pill bg-primary" />
          <span>{line.text}</span>
          <span aria-hidden className="hidden transition-transform group-hover:translate-x-0.5 sm:inline">→</span>
        </button>
      )}
    </header>
  );
}

/**
 * One line, and only one: whichever of these is true first. A list of everything that is going on is
 * what the queue underneath is for.
 */
function contextLine(data: Portal, today: string, t: (k: string, v?: Record<string, string | number>) => string, lang: 'uk' | 'en') {
  const next = data.schedule.upcoming[0];
  if (next && (Date.parse(next.starts_at) - Date.now()) < 48 * 3600e3) {
    // «сьогодні» and «завтра» go inside a sentence; a date keeps its own spelling («23 Sep», not «23 sep»)
    const when = fmtRelativeDay(next.starts_at, lang, t);
    const word = when === t('common.today') || when === t('common.tomorrow') ? when.toLowerCase() : when;
    return { to: 'sessions', text: t('portal.ctx.meeting', { when: word, time: fmtTime(next.starts_at, lang) }) };
  }
  if (data.messages_unread > 0) return { to: 'chat', text: t('portal.ctx.reply', { name: data.therapist_name.split(' ')[0] }) };
  if (next) return { to: 'sessions', text: t('portal.ctx.meetingDay', { day: fmtDate(next.starts_at, lang, 'EEEE, d MMMM'), time: fmtTime(next.starts_at, lang) }) };
  const last = data.journal[0];
  if (last && dayInZone(new Date(last.at)) !== today) {
    const day = fmtRelativeDay(last.at, lang, t);
    return { to: 'journal', text: t('portal.ctx.wrote', { day: day === t('common.yesterday') ? day.toLowerCase() : day }) };
  }
  return null;
}

/**
 * The line of the day.
 *
 * Set large and in a serif, because it is the one piece of text on this screen that is meant to be
 * read rather than scanned. Keeping it puts it on a shelf; «не моє» brings one other line — once, so
 * it cannot turn into a slot machine — and teaches the pick what to leave out. Neither is a rating:
 * there is no thumb, no count, and nothing is sent anywhere a therapist reads it.
 */
export function QuoteBand({ onWrite }: { onWrite: (text: string) => void }) {
  const { t, lang } = useT();
  const { data } = usePortal();
  const [quote, setQuote] = useState<Quote | null>(data.quote ?? null);
  const [swapping, setSwapping] = useState(false);
  // one request at a time: a quick double tap sent «keep» and «take back» together, and whichever answer
  // came home last decided what the screen said — sometimes the opposite of what the server held
  const busy = useRef(false);
  const [shelf, setShelf] = useState(false);
  const keep = useRef<HTMLButtonElement>(null);
  useEffect(() => { setQuote(data.quote ?? null); }, [data.quote]);
  if (!quote) return null;

  const text = lang === 'en' ? quote.en : quote.uk;
  const author = lang === 'en' ? quote.author_en : quote.author_uk;

  const react = async (reaction: 'like' | 'dislike' | null) => {
    if (busy.current) return;
    busy.current = true;
    const before = quote;
    // the mark answers the finger at once; the server only confirms it
    if (reaction !== 'dislike') setQuote({ ...quote, reaction });
    if (reaction === 'like') ambientBurst(keep.current);
    if (reaction === 'dislike') setSwapping(true);
    try {
      const now = await call<Quote>('PUT', `/quotes/${quote.code}/reaction`, { reaction });
      if (reaction === 'dislike') {
        window.setTimeout(() => {
          setQuote(now); setSwapping(false);
          // «не моє» is gone once it is spent, and focus went with it to <body>: it is handed to the
          // control that stays, and the new line is announced by the live region it arrived in
          keep.current?.focus();
          // released only now: for those 220 ms the old line is still in state, and a tap on «Залишити
          // собі» would have kept the very line that was just waved away
          busy.current = false;
        }, 220);
        return;
      }
      setQuote(now);
    } catch {
      setQuote(before); setSwapping(false);
    }
    busy.current = false;
  };

  const kept = quote.reaction === 'like';
  const passed = quote.reaction === 'dislike';
  return (
    // The featured tile of the day. Everything about the line lives inside it: the shelf in its
    // corner, the three things that can be done with it along its foot. They used to be a row of
    // unrelated pills on the ground with «Мої слова» alone at the far edge of the window.
    <section aria-label={t('portal.quote.title')} className="tile-feat flex h-full flex-col">
      <div className="pad flex items-center justify-between gap-3 pb-0">
        <span className="label feat-2 text-[12.5px] font-semibold">{t('portal.quote.title')}</span>
        <button type="button" onClick={() => setShelf(true)} className="btn-feat-quiet -mr-2 inline-flex items-center gap-1.5">
          <IconKeep size={15} />{t('portal.quote.shelf')}
        </button>
      </div>

      <figure aria-live="polite" className={clsx('m-0 grid flex-1 content-center gap-3 px-[var(--pad)] py-5 transition-opacity', swapping && 'opacity-0')}>
        <blockquote className="m-0 max-w-[26ch] font-serif italic leading-[1.22] [text-wrap:balance] text-[clamp(1.4rem,1rem+1.15vw,2.2rem)]">{text}</blockquote>
        {author && <figcaption className="label feat-2 text-[12.5px] font-semibold">{author}</figcaption>}
      </figure>

      <div className="pad flex flex-wrap items-center gap-2 pt-0">
        <button ref={keep} type="button" aria-pressed={kept} onClick={() => react(kept ? null : 'like')} className="btn-feat">
          <IconKeep size={17} active={kept} />{t(kept ? 'portal.quote.kept' : 'portal.quote.keep')}
        </button>
        <button type="button" onClick={() => onWrite(text)} className="btn-feat-ghost">
          <IconPen size={17} />{t('portal.quote.write')}
        </button>
        {/* once a day: after that the line stays, and the control that would spin it is gone */}
        {!kept && !passed && !quote.swapped && (
          <button type="button" onClick={() => react('dislike')} className="btn-feat-quiet ml-auto inline-flex items-center gap-1.5">
            <IconClose size={14} />{t('portal.quote.notMine')}
          </button>
        )}
      </div>

      <Dialog open={shelf} onOpenChange={setShelf} title={t('portal.quote.shelf')}>
        {shelf && <Shelf />}
      </Dialog>
    </section>
  );
}

function Shelf() {
  const { t, lang } = useT();
  const [rows, setRows] = useState<Quote[] | null>(null);
  useEffect(() => { call<Quote[]>('GET', '/quotes/kept').then(setRows).catch(() => setRows([])); }, []);
  if (!rows) return <div className="h-24" />;
  if (!rows.length) return <div className="py-6 text-center text-[15px] text-text-2">{t('portal.quote.shelfEmpty')}</div>;
  return (
    <ul className="m-0 grid list-none gap-5 p-0">
      {rows.map((q) => (
        <li key={q.code} className="grid gap-1">
          <span className="font-serif text-[19px] italic leading-snug">{lang === 'en' ? q.en : q.uk}</span>
          {(lang === 'en' ? q.author_en : q.author_uk) && (
            <span className="label text-[11px] font-semibold text-text-3">{lang === 'en' ? q.author_en : q.author_uk}</span>
          )}
        </li>
      ))}
    </ul>
  );
}
