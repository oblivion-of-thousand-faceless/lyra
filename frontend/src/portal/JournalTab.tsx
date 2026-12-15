// "Записи" — the journal, and the days it was kept.
//
// It used to be one endless feed. Taras: a stream makes every entry look the same, and you stop
// noticing whether you wrote yesterday at all — "якщо я 5 днів бачу, що в мене там було все записано,
// то я хочу і на 6 день". So the days come first, as a shape: twelve weeks, a filled cell for every
// day with an entry, and a run of days drawn as one continuous bar rather than separate dots. A run
// you can see is the thing that carries you into the sixth day; a number counting it is a streak, and
// a streak in therapy punishes the first lapse.
//
// The composer is open at the top, not behind a button. Writing is the whole point of this screen.
//
// And it is a page, not a form (2026-09-21: «сухі та нецікаві»). The day's question stands on the
// ground in a serif, as the door; under it is a sheet that is already open and set in the same serif,
// because what somebody writes about their own day should not look like a support ticket. The past
// is laid out by day with the date large in the margin — a rhythm the eye can walk down — and beside
// it, the calendar and one entry from about a month ago, which is the quiet proof that things move.
import { useEffect, useMemo, useRef, useState } from 'react';
import { flushSync } from 'react-dom';
import { clsx } from 'clsx';
import { useT } from '../lib/i18n';
import { fmtDate, fmtTime } from '../lib/format';
import { dayInZone } from '../lib/tz';
import type { JournalEntry, JournalKind } from '../lib/types';
import { Button } from '../components/ui/Button';
import { Card, Chip, EmptyState } from '../components/ui/Card';
import { Dialog } from '../components/ui/Dialog';
import { Field, Input, Textarea } from '../components/ui/Field';
import { Switch } from '../components/ui/Misc';
import { IconEyeOff, IconJournal, IconPlus } from '../components/icons/Icons';
import { JournalEntryView, MOOD, TAGS, THOUGHT_FIELDS, tagLabel } from '../components/domain/Journal';
// the same control as the check-in: a value is a word on a scale, and an emoji only illustrates it.
// Two screens of one product disagreeing about that is how the emoji-as-value came back
import { MoodScale } from './Checkin';
import { ambientBurst } from './ambient/Ambient';
import { call, usePortal } from './api';

/** The same eight seconds the check-in gives back, for the same reason. */
const UNDO_MS = 8000;
const DAY = 86400000;

export function JournalTab() {
  const { t, lang } = useT();
  const { data, reload, today } = usePortal();
  const [writing, setWriting] = useState<JournalKind | null>(null);
  const [day, setDay] = useState<string | null>(null);
  // by the practice's day, like the date printed above it — not the browser's
  const prompt = t(`journal.prompts.${Number(today.slice(8)) % 7}`);

  // Deleting what somebody wrote used to happen on one tap of a twelve-pixel link, with no way back —
  // in the one screen of the product where that is least forgivable. The row goes at once, the words
  // are still there, and only when the strip times out does the entry actually leave. The check-in
  // already works this way for a single number.
  const [dropping, setDropping] = useState<number | null>(null);
  const timer = useRef<number | null>(null);
  const dropNow = async (id: number) => {
    if (timer.current) { window.clearTimeout(timer.current); timer.current = null; }
    setDropping(null);
    try { await call('DELETE', `/journal/${id}`); await reload(); } catch { /* ignore */ }
  };
  const drop = (id: number) => {
    if (dropping !== null && dropping !== id) void dropNow(dropping);
    setDropping(id);
    timer.current = window.setTimeout(() => dropNow(id), UNDO_MS);
  };
  useEffect(() => () => { if (timer.current) window.clearTimeout(timer.current); }, []);

  // the day an entry belongs to is the one the person was living in, not the one in UTC
  const all = data.journal.filter((e) => e.id !== dropping);
  const shown = day ? all.filter((e) => dayInZone(new Date(e.at)) === day) : all;

  const page = useRef<HTMLDivElement>(null);
  const [open, setOpen] = useState<number | null>(null);
  const opened = all.find((e) => e.id === open) ?? null;

  return (
    <div className="grid gap-6 sm:gap-8">
      <h1 className="sr-only">{t('journal.title')}</h1>

      <div className="bento">
        {/* The question and the page on the left; beside them, one tile the same height — the day's
            rhythm on top and, under it, what the person wrote a month ago. The two were stacked cards
            of unrelated shapes and read as leftovers (Taras, 2026-09-22). */}
        <div className="bento-col md:col-span-6 xl:col-span-7">
          {/* the question of the day, as the door to the page under it */}
          <button type="button" data-ambient-clear onClick={() => page.current?.querySelector('textarea')?.focus()}
            className="grid gap-3 px-1 pt-1 text-left sm:pt-3">
            <span className="label text-[13px] font-semibold text-text-2">{fmtDate(today, lang, 'EEEE, d MMMM')}</span>
            <span className="max-w-[22ch] font-serif italic leading-[1.12] [text-wrap:balance] text-[clamp(2rem,1.1rem+2.4vw,3.6rem)]">{prompt}</span>
          </button>
          <div ref={page}><QuickEntry prompt={prompt} onMore={(k) => setWriting(k)} page /></div>
        </div>
        <div className="md:col-span-6 xl:col-span-5">
          <Card className="flex h-full flex-col divide-y divide-line overflow-hidden">
            <Rhythm entries={data.journal} today={today} selected={day} onSelect={(d) => setDay(day === d ? null : d)} />
            <MonthAgo today={today} onOpen={(d) => setDay(d)} bare />
          </Card>
        </div>
      </div>

      {dropping !== null && (
        <div role="status" className="slide-up surface-2 pad-row flex items-center gap-3 bg-panel-2 text-[14px]">
          <span className="min-w-0 flex-1">{t('journal.deleted')}</span>
          <button type="button" autoFocus
            onClick={() => {
              if (timer.current) window.clearTimeout(timer.current);
              const back = dropping;
              // the strip unmounts on this click, so focus has to be handed somewhere deliberately:
              // to the entry that just came back, which is also what a screen reader should read next
              flushSync(() => setDropping(null));
              document.getElementById(`journal-entry-${back}`)?.focus();
            }}
            className="flex-none pill px-3 py-1 text-[13px] font-semibold text-primary hover:bg-panel">{t('portal.undo')}</button>
        </div>
      )}

      {/* Every entry is one card of one shape. A thought record is six fields tall, a note is a line
          and «три добрі речі» is three — shown whole, in a column with the dates beside them, they
          made a ragged page of mismatched blocks (Taras, 2026-09-22). Here each is its date, its kind,
          four lines of what it says and its mood, the same height as its neighbours; the whole entry
          opens on a tap. */}
      <section className="grid gap-4">
        <div data-ambient-clear className="flex flex-wrap items-baseline justify-between gap-3 px-1">
          <h2 className="t-title m-0">{day ? fmtDate(day, lang, 'd MMMM') : t('journal.title')}</h2>
          {day && <button type="button" onClick={() => setDay(null)} className="text-[14px] font-semibold text-primary">{t('journal.allDays')}</button>}
        </div>
        {shown.length ? (
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3 xl:gap-5 [&>*]:min-w-0">
            {shown.map((e) => <EntryCard key={e.id} e={e} today={today} onOpen={() => setOpen(e.id)} />)}
          </div>
        ) : (
          <Card>
            <EmptyState icon={<IconJournal size={30} />}
              title={day ? t('journal.noneThatDay') : t('journal.none')}
              hint={day ? undefined : t('journal.noneHint')}
              action={day ? <Button onClick={() => setDay(null)}>{t('journal.allDays')}</Button> : undefined} />
          </Card>
        )}
      </section>

      <Dialog open={!!opened} onOpenChange={(o) => !o && setOpen(null)} wide
        title={opened ? fmtDate(opened.at, lang, 'EEEE, d MMMM') : ''}>
        {opened && (
          <div className="-mx-5 -my-2">
            <JournalEntryView e={opened} lang={lang} page
              onTogglePrivate={async () => { try { await call('PATCH', `/journal/${opened.id}`, { private: !opened.private_entry }); await reload(); } catch { /* ignore */ } }}
              onDelete={() => { setOpen(null); drop(opened.id); }} />
          </div>
        )}
      </Dialog>

      <Dialog open={!!writing} onOpenChange={(o) => !o && setWriting(null)} title={writing ? t(`journal.kind.${writing}`) : ''} wide={writing === 'thought'}>
        {writing && <EntryForm kind={writing} prompt={prompt} onDone={() => setWriting(null)} />}
      </Dialog>
    </div>
  );
}

/**
 * Writing, without a door in front of it. One line grows into a field as soon as it is touched; the
 * two shaped kinds of entry — three good things, a thought record — stay one tap away beside it.
 */
export function QuickEntry({ prompt, onMore, compact, page, fill }: {
  prompt: string; onMore: (k: JournalKind) => void; compact?: boolean;
  /** In a row beside a taller tile: the sheet takes the height rather than leaving it under itself. */
  fill?: boolean;
  /** The journal's own sheet: open from the start, set in the serif, and its question is drawn above it. */
  page?: boolean;
}) {
  const { t } = useT();
  const { reload } = usePortal();
  const [text, setText] = useState('');
  const [open, setOpen] = useState(!!page);
  const [busy, setBusy] = useState(false);
  const [priv, setPriv] = useState(false);
  const sheet = useRef<HTMLDivElement>(null);

  const save = async () => {
    if (!text.trim()) return;
    setBusy(true);
    try {
      await call('POST', '/journal', { kind: 'journal', text, tags: [], private_entry: priv });
      ambientBurst(sheet.current);
      setText(''); setOpen(!!page); await reload();
    }
    catch { /* the text stays where it is */ }
    setBusy(false);
  };

  return (
    <Card className={clsx('pad', fill && 'flex h-full flex-col')}>
      <div ref={sheet} />
      {!compact && !page && <div className="mb-2 text-[13px] italic text-text-3">«{prompt}»</div>}
      <Textarea rows={page ? 6 : open ? 4 : 1} value={text} onFocus={() => setOpen(true)}
        onChange={(e) => { setText(e.target.value); if (!open) setOpen(true); }}
        placeholder={t('journal.quickPlaceholder')}
        className={clsx('resize-none transition-[height]', (page || fill) && 'font-serif text-[19px] leading-relaxed xl:text-[21px]', fill && 'min-h-0 flex-1')} />
      <div className={clsx('mt-2.5 flex flex-wrap items-center gap-2', fill && 'mt-auto pt-2.5')}>
        {open ? (
          <>
            <Button variant="primary" onClick={save} loading={busy} disabled={!text.trim()}>{t('common.save')}</Button>
            {page ? (
              <>
                <Button variant="ghost" onClick={() => onMore('gratitude')}><IconPlus size={15} />{t('journal.kind.gratitude')}</Button>
                <Button variant="ghost" onClick={() => onMore('thought')}><IconPlus size={15} />{t('journal.kind.thought')}</Button>
              </>
            ) : <Button variant="ghost" onClick={() => { setText(''); setOpen(false); }}>{t('common.cancel')}</Button>}
            <label className="ml-auto flex items-center gap-2 text-[13px] text-text-2">
              {t('journal.private')}<Switch checked={priv} onCheckedChange={setPriv} name={t('journal.visibility')} />
            </label>
          </>
        ) : (
          <>
            <Button variant="ghost" onClick={() => onMore('gratitude')}><IconPlus size={15} />{t('journal.kind.gratitude')}</Button>
            <Button variant="ghost" onClick={() => onMore('thought')}><IconPlus size={15} />{t('journal.kind.thought')}</Button>
          </>
        )}
      </div>
    </Card>
  );
}

/**
 * One entry from about a month ago.
 *
 * Change in therapy is too slow to feel from inside a week, and the journal is the only place in the
 * product that holds the evidence. No comparison is drawn and nothing is scored: the person's own
 * words, in their own hand, from far enough back to be read as somebody they have moved on from.
 */
export function MonthAgo({ today, onOpen, bare }: { today: string; onOpen: (day: string) => void; bare?: boolean }) {
  const { t, lang } = useT();
  const { data } = usePortal();
  const found = useMemo(() => {
    const now = Date.parse(`${today}T12:00:00Z`);
    let best: { e: (typeof data.journal)[number]; off: number } | null = null;
    data.journal.forEach((e) => {
      if (!e.text?.trim()) return;
      const age = (now - Date.parse(`${dayInZone(new Date(e.at))}T12:00:00Z`)) / DAY;
      if (age < 21 || age > 45) return;
      const off = Math.abs(age - 30);
      if (!best || off < best.off) best = { e, off };
    });
    return (best as { e: (typeof data.journal)[number] } | null)?.e ?? null;
  }, [data.journal, today]);
  if (!found) return null;
  const day = dayInZone(new Date(found.at));
  // the same shape as «Останній запис» beside it: one card, one head, one hand — only the date is
  // coloured, because that is the one thing that is different about it
  return (
    <button type="button" onClick={() => onOpen(day)} className={clsx('pad group grid w-full content-start gap-2 text-left transition active:scale-[.995]', bare ? 'flex-1 hover:bg-panel-2' : 'surface h-full')}>
      <span className="flex items-baseline justify-between gap-2">
        <span className="t-title">{t('journal.monthAgo')}</span>
        <span className="text-[13px] font-semibold text-primary">{fmtDate(day, lang, 'd MMMM')}</span>
      </span>
      <span className="line-clamp-4 whitespace-pre-wrap font-serif text-[18px] leading-relaxed text-text-2">{found.text}</span>
    </button>
  );
}

/**
 * One entry, in the one shape every entry has.
 */
function EntryCard({ e, today, onOpen }: { e: JournalEntry; today: string; onOpen: () => void }) {
  const { t, lang } = useT();
  const day = dayInZone(new Date(e.at));
  const f = e.fields ?? {};
  // what the entry says, in four lines: a thought record is the thought and what it became
  const lines = e.kind === 'thought'
    ? [String(f.thought ?? f.situation ?? ''), String(f.alternative ?? '')].filter(Boolean)
    : e.kind === 'gratitude' ? e.text.split(/\s*[·\n]\s*/).filter(Boolean) : [e.text];
  return (
    <button type="button" id={`journal-entry-${e.id}`} onClick={onOpen}
      className="surface pad group flex h-[232px] w-full flex-col gap-3 text-left transition hover:-translate-y-0.5 active:scale-[.995]">
      <span className="flex items-center gap-3">
        <span className="font-display text-[30px] font-extrabold leading-none tabular-nums text-primary">{Number(day.slice(8))}</span>
        <span className="grid leading-tight">
          <span className="label text-[12px] font-semibold text-text-2">{fmtDate(day, lang, 'LLLL')}</span>
          <span className="text-[12px] text-text-3">{day === today ? t('common.today') : fmtDate(day, lang, 'EEEE')} · {fmtTime(e.at, lang)}</span>
        </span>
        <span className="ml-auto"><Chip tone={e.kind === 'thought' ? 'violet' : e.kind === 'gratitude' ? 'ok' : 'neutral'}>{t(`journal.kind.${e.kind}`)}</Chip></span>
      </span>
      <span className="min-h-0 flex-1 overflow-hidden">
        {e.kind === 'gratitude' ? (
          <span className="grid gap-1 font-serif text-[16.5px] leading-snug">
            {lines.slice(0, 3).map((l, i) => <span key={i} className="truncate"><span aria-hidden className="text-primary">· </span>{l}</span>)}
          </span>
        ) : e.kind === 'thought' ? (
          <span className="grid gap-1.5 font-serif text-[16.5px] leading-snug">
            <span className="line-clamp-2 text-text-2">«{lines[0]}»</span>
            {lines[1] && <span className="line-clamp-2"><span aria-hidden className="text-primary">→ </span>{lines[1]}</span>}
          </span>
        ) : (
          <span className="line-clamp-4 whitespace-pre-wrap font-serif text-[16.5px] leading-snug">{lines[0]}</span>
        )}
      </span>
      <span className="flex items-center gap-2 text-[12.5px] text-text-3">
        {e.mood && <span role="img" aria-label={t(`mood.${e.mood}`)} className="text-[17px] leading-none">{MOOD[e.mood]}</span>}
        {e.tags.slice(0, 2).map((tg) => <span key={tg} className="pill bg-panel-2 px-2 py-0.5">{tagLabel(t, tg)}</span>)}
        {e.private_entry && <span className="inline-flex items-center gap-1"><IconEyeOff size={13} />{t('journal.onlyMine')}</span>}
        <span aria-hidden className="ml-auto transition-transform group-hover:translate-x-0.5">→</span>
      </span>
    </button>
  );
}

/**
 * The rhythm of the writing: sixteen weeks as a strip of small marks, a column to a week.
 *
 * It was a calendar — eight rows of numbered cells, most of them empty numbers, as tall as the
 * composer beside it — and Taras disliked it as squares and as circles, because the fault was not
 * the shape of the cell: a month grid is a tool for finding a date, and nobody comes here to find a
 * date. What this has to show is whether the writing is alive, at a glance, and let a day be picked.
 * So: no numbers, one mark a day, the months named above, the day under the pointer named below.
 * Nothing is counted: a number here would be a streak.
 */
function Rhythm({ entries, today, selected, onSelect }: {
  entries: JournalEntry[]; today: string; selected: string | null; onSelect: (d: string) => void;
}) {
  const { t, lang } = useT();
  const N = 16;
  const per = useMemo(() => {
    const m = new Map<string, number>();
    entries.forEach((e) => { const k = dayInZone(new Date(e.at)); m.set(k, (m.get(k) ?? 0) + 1); });
    return m;
  }, [entries]);
  const weeks = useMemo(() => {
    const d = new Date(`${today}T00:00:00Z`);
    const monday = new Date(d.getTime() - ((d.getUTCDay() + 6) % 7) * DAY);
    return Array.from({ length: N }, (_, w) => Array.from({ length: 7 }, (_, i) =>
      new Date(monday.getTime() - (N - 1 - w) * 7 * DAY + i * DAY).toISOString().slice(0, 10)));
  }, [today]);
  const first = weeks[0][0];
  const [focus, setFocus] = useState(today);
  const [hover, setHover] = useState<string | null>(null);
  useEffect(() => { if (!weeks.some((w) => w.includes(focus))) setFocus(today); }, [weeks, focus, today]);
  const grid = useRef<HTMLDivElement>(null);
  const move = (e: React.KeyboardEvent) => {
    // a column is a week here, so across is seven days and down is one
    const step = { ArrowLeft: -7, ArrowRight: 7, ArrowUp: -1, ArrowDown: 1 }[e.key];
    if (!step) return;
    e.preventDefault();
    const d = new Date(Date.parse(focus) + step * DAY).toISOString().slice(0, 10);
    if (d > today || d < first) return;
    setFocus(d);
    grid.current?.querySelector<HTMLElement>(`[data-day="${d}"]`)?.focus();
  };
  const named = hover ?? selected;
  return (
    <div className="pad">
      <div className="flex items-baseline justify-between gap-2">
        <h2 className="t-title m-0">{t('journal.rhythm')}</h2>
        {/* the day under the pointer, in words: the marks carry no numbers of their own */}
        <span className="text-[13.5px] text-text-2" aria-live="polite">
          {named ? `${fmtDate(named, lang, 'EEEE, d MMMM')}${per.get(named) ? ` · ${t('journal.written')}` : ''}` : ''}
        </span>
      </div>
      <div className="mt-4 grid grid-cols-[auto_minmax(0,1fr)] gap-x-2">
        <span />
        <div className="grid text-[11.5px] text-text-3" style={{ gridTemplateColumns: `repeat(${N}, minmax(0, 1fr))` }}>
          {weeks.map((w, i) => {
            const m = fmtDate(w[0], lang, 'LLL');
            return <span key={i} className="whitespace-nowrap">{i === 0 || fmtDate(weeks[i - 1][0], lang, 'LLL') !== m ? m : ''}</span>;
          })}
        </div>
        <div className="mt-1.5 grid grid-rows-7 gap-[5px] text-[11px] leading-none text-text-3">
          {[0, 1, 2, 3, 4, 5, 6].map((i) => <span key={i} className="flex items-center">{i % 2 === 0 ? t(`weekday.short.${i}`) : ''}</span>)}
        </div>
        <div ref={grid} role="grid" aria-label={t('journal.rhythm')} onKeyDown={move} onMouseLeave={() => setHover(null)}
          className="mt-1.5 grid gap-[5px]" style={{ gridTemplateColumns: `repeat(${N}, minmax(0, 1fr))` }}>
          {weeks.map((w, wi) => (
            <div key={wi} role="row" className="grid grid-rows-7 gap-[5px]">
              {w.map((d) => {
                const n = per.get(d) ?? 0, future = d > today;
                return (
                  <span key={d} role="gridcell" className="grid">
                    <button type="button" data-day={d} disabled={future} tabIndex={d === focus ? 0 : -1}
                      onClick={() => { setFocus(d); onSelect(d); }} onMouseEnter={() => setHover(d)} onFocus={() => setHover(d)}
                      aria-selected={selected === d}
                      aria-label={`${fmtDate(d, lang, 'EEEE, d MMMM')}${n ? `: ${t('journal.written')}` : ''}`}
                      className={clsx('aspect-square w-full max-w-[22px] rounded-mark transition-transform hover:scale-125',
                        future ? 'bg-transparent' : n > 1 ? 'bg-primary' : n === 1 ? 'bg-primary/70' : 'bg-panel-3',
                        d === today && 'ring-2 ring-primary ring-offset-2 ring-offset-panel',
                        selected === d && 'outline outline-2 outline-offset-2 outline-text')} />
                  </span>
                );
              })}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}

export function EntryForm({ kind, prompt, onDone, plain }: {
  kind: JournalKind; prompt: string; onDone: () => void;
  /** Writing about one particular line: the line and a page, and nothing else. A mood scale and a
   *  row of tags under «написати про це» were questions that had nothing to do with it. */
  plain?: boolean;
}) {
  const { t } = useT();
  const { reload } = usePortal();
  const [text, setText] = useState('');
  const [mood, setMood] = useState<number | null>(null);
  const [tags, setTags] = useState<string[]>([]);
  const [priv, setPriv] = useState(false);
  const [f, setF] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  const filled = kind === 'thought' ? THOUGHT_FIELDS.some((k) => f[k]?.trim()) : text.trim().length > 0;
  const submit = async () => {
    if (!filled) return;
    setBusy(true);
    const fields = kind === 'thought' ? Object.fromEntries(THOUGHT_FIELDS.map((k) => [k, k.startsWith('intensity') ? (f[k] === undefined || f[k] === '' ? '' : Number(f[k])) : (f[k] ?? '')])) : undefined;
    try { await call('POST', '/journal', { kind, text, mood, tags, fields, private_entry: priv }); await reload(); onDone(); } catch { /* keep the text */ }
    setBusy(false);
  };
  const Slider = ({ k, label }: { k: 'intensity' | 'intensity_after'; label: string }) => (
    <div><div className="mb-1 flex justify-between text-xs font-semibold text-text-3"><span>{label}</span><span className="tabular-nums text-text">{f[k] ?? 50}</span></div>
      <input type="range" min={0} max={100} step={5} value={f[k] ?? 50} onChange={(e) => setF({ ...f, [k]: e.target.value })} className="w-full accent-[var(--primary)]" aria-label={label} /></div>
  );
  return (
    <form className="grid gap-3" onSubmit={(e) => { e.preventDefault(); submit(); }}>
      {kind === 'thought' ? (
        <>
          <div className="text-sm text-text-2">{t('thought.hint')}</div>
          <Field label={t('thought.situation')}><Textarea rows={2} value={f.situation ?? ''} onChange={(e) => setF({ ...f, situation: e.target.value })} autoFocus /></Field>
          <Field label={t('thought.thought')}><Textarea rows={2} value={f.thought ?? ''} onChange={(e) => setF({ ...f, thought: e.target.value })} /></Field>
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label={t('thought.emotion')}><Input value={f.emotion ?? ''} onChange={(e) => setF({ ...f, emotion: e.target.value })} /></Field>
            <Slider k="intensity" label={t('thought.intensity')} />
          </div>
          <Field label={t('thought.evidenceFor')}><Textarea rows={2} value={f.evidence_for ?? ''} onChange={(e) => setF({ ...f, evidence_for: e.target.value })} /></Field>
          <Field label={t('thought.evidenceAgainst')}><Textarea rows={2} value={f.evidence_against ?? ''} onChange={(e) => setF({ ...f, evidence_against: e.target.value })} /></Field>
          <Field label={t('thought.alternative')}><Textarea rows={2} value={f.alternative ?? ''} onChange={(e) => setF({ ...f, alternative: e.target.value })} /></Field>
          <Slider k="intensity_after" label={t('thought.intensityAfter')} />
        </>
      ) : (
        <>
          {kind === 'journal' && (plain
            ? <div className="font-serif text-[20px] italic leading-snug text-text">{prompt}</div>
            : <div className="text-sm italic text-text-3">«{prompt}»</div>)}
          <Textarea rows={kind === 'gratitude' ? 3 : plain ? 7 : 5} className={plain ? 'font-serif text-[18px] leading-relaxed' : undefined} value={text} onChange={(e) => setText(e.target.value)} placeholder={t(kind === 'gratitude' ? 'journal.gratitudePlaceholder' : 'journal.placeholder')} autoFocus />
          {plain ? null : mood === null ? (
            <button type="button" onClick={() => setMood(3)}
              className="justify-self-start pill bg-panel-3 px-3 py-1.5 text-[13px] font-semibold text-text-2 transition-colors hover:bg-panel-2">
              {t('journal.addMood')}
            </button>
          ) : (
            <div>
              <MoodScale value={mood} onChange={setMood} />
              <button type="button" onClick={() => setMood(null)} className="mt-1 text-[12px] font-semibold text-text-3 hover:text-text-2">
                {t('journal.dropMood')}
              </button>
            </div>
          )}
          {!plain && <div className="flex flex-wrap gap-1.5">{TAGS.map((tg) => <button key={tg} type="button" onClick={() => setTags(tags.includes(tg) ? tags.filter((x) => x !== tg) : [...tags, tg])} className={clsx('pill px-2.5 py-0.5 text-xs', tags.includes(tg) ? 'bg-cta text-cta-ink' : 'bg-panel-3 text-text-2')}>{t(`tag.${tg}`)}</button>)}</div>}
        </>
      )}
      <div className="flex items-center justify-between gap-3 rounded-inner bg-panel-2 px-3 py-2">
        <div className="flex items-center gap-2 text-sm"><span>{t('journal.private')}</span><span className="text-xs text-text-3">· {t('journal.privateHint')}</span></div>
        <Switch checked={priv} onCheckedChange={setPriv} name={t('journal.visibility')} />
      </div>
      <Button type="submit" variant="primary" size="lg" loading={busy} disabled={!filled}>{t('common.save')}</Button>
    </form>
  );
}
