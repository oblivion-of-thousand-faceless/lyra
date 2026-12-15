// «Сьогодні»: a place first, a queue second.
//
// Two earlier versions failed in opposite directions. The first opened with a gradient hero carrying
// a greeting, a question, five large faces and a flame with a streak count — an interrogation. The
// second cut all of that down to one 17-pixel line above a column of grey panels, and read as a form
// to be filled in: «надто суха, відлякує» (Taras, 2026-09-21), on the home screen of somebody who
// came here because something hurts.
//
// So the top of the day is not a panel at all. The person's name, set large; one line about what is
// actually next; and the day's words in a serif — standing on the living ground, which carries one
// light for every day they have shown up. Underneath, what there is to do on the left, and who they
// are doing it with on the right. The check-in is still a quiet row: nobody is asked how they are
// before they have been said hello to.
import { useState } from 'react';
import { clsx } from 'clsx';
import { useT } from '../lib/i18n';
import { fmtDate, fmtTime, weekdayShort } from '../lib/format';
import { dayInZone } from '../lib/tz';
import type { Instrument, JournalKind } from '../lib/types';
import { Card, CardHeader, Chip } from '../components/ui/Card';
import { Button } from '../components/ui/Button';
import { Avatar } from '../components/ui/Avatar';
import { Dialog } from '../components/ui/Dialog';
import { InstrumentForm } from '../components/domain/Measures';
import { IconApp } from '../components/icons/Icons';
import { MOOD, tagLabel } from '../components/domain/Journal';
import { CheckinRow } from './Checkin';
import { TodayList } from './TodayList';
import { QuickEntry, EntryForm, MonthAgo } from './JournalTab';
import { MethodCard } from './MethodScreen';
import { Hero, QuoteBand } from './Hero';
import { call, queueLeft, usePortal, type ScheduleRow } from './api';

export function TodayTab({ goTo }: { goTo: (tab: string) => void }) {
  const { t, lang } = useT();
  const { data, reload, instruments, openMethod, today } = usePortal();
  const [filling, setFilling] = useState<{ id: number; inst: Instrument } | null>(null);
  const [thanks, setThanks] = useState(false);
  const [sendFailed, setSendFailed] = useState(false);
  const [writing, setWriting] = useState<JournalKind | null>(null);
  // the day's line, when that is what is being written about: it takes the prompt's place
  const [about, setAbout] = useState<string | null>(null);
  const runs = data.methods.filter((m) => m.status === 'active');
  const next = data.schedule.upcoming[0];
  const pack = data.schedule.packages.find((p) => p.left > 0);
  const left = queueLeft(data, today);
  // by the practice's day, like the date printed above it — not the browser's
  const prompt = t(`journal.prompts.${Number(today.slice(8)) % 7}`);

  const queue = (
    <Card className="h-full overflow-hidden">
      <CardHeader title={t('portal.queue.title')} sub={left ? t('portal.queue.left', { count: left }) : t('portal.queue.allDone')} />
      <div className="divide-y divide-line">
        <CheckinRow />
        <TodayList onMeasure={(id, code) => {
          const inst = instruments.find((i) => i.code === code);
          if (inst) setFilling({ id, inst });
        }} />
      </div>
    </Card>
  );

  return (
    <div className="grid gap-6">
      {/* A bento, not a column. The greeting stands on the ground and the day's words are the one
          tile that carries colour; under them, what there is to do, who it is with, and what the
          person is in the middle of — each a tile of the weight it deserves, filling the window. */}
      <div className="bento">
        {/* Row one: the greeting, top-left and starting at the top — and the day's words in the corner,
            which is where they belonged (Taras, 2026-09-22). No tile in a row is taller than its content
            needs: an empty band under a greeting or under a chart was air, and air is what read as
            «пусті місця». */}
        <div className="grid content-start md:col-span-6 xl:col-span-7">
          <div className="pt-1 sm:pt-3"><Hero goTo={goTo} /></div>
        </div>
        <div className="md:col-span-6 xl:col-span-5">
          <QuoteBand onWrite={(text) => { setAbout(text); setWriting('journal'); }} />
        </div>

        {/* Row two: what there is to do, and the two facts beside it. The queue grows with its rows;
            the two tiles beside it are as tall as it is and fill that height with their own content,
            the figure of the meeting and the programme's days — not with a gap. */}
        <div className="md:col-span-6 xl:col-span-5">{queue}</div>
        <div className="md:col-span-3 xl:col-span-4">
          <Meeting next={next} pack={pack} goTo={goTo} />
        </div>
        <div className="stack md:col-span-3 xl:col-span-3">
          {runs.map((r) => <MethodCard key={r.run_id} run={r} onOpen={() => openMethod(r.run_id)} />)}
          {data.apps.map((a) => <AppCard key={a.code} app={a} onOpen={() => goTo(`app:${a.code}`)} />)}
        </div>

        {/* Row three: the week and the page, the same height */}
        <div className="md:col-span-6 xl:col-span-5">
          <Week onOpen={() => goTo('record/progress')} />
        </div>
        <div className="md:col-span-6 xl:col-span-7">
          {/* a page to write on, on the day itself — not behind a tab you have to remember to open */}
          <QuickEntry prompt={prompt} onMore={(k) => { setAbout(null); setWriting(k); }} fill />
        </div>

        {/* what was written lately, and about a month ago: the journal's two quiet proofs that things move */}
        {data.journal.find((e) => e.text?.trim()) && (
          <div className="md:col-span-3 xl:col-span-6"><Lately onOpen={() => goTo('record')} /></div>
        )}
        <div className="md:col-span-3 xl:col-span-6"><MonthAgo today={today} onOpen={() => goTo('record')} /></div>
      </div>

      <Dialog open={!!filling} onOpenChange={(o) => { if (!o) { setFilling(null); setSendFailed(false); } }}
        title={filling?.inst.title[lang] ?? ''} wide>
        {filling && (
          <>
            {/* inside the dialog, because the dialog stays open on a refusal — a sibling of it is behind
                the modal's own overlay, which is where this alert used to be: invisible and inert */}
            {sendFailed && (
              <div role="alert" className="mb-3 rounded-inner bg-warning-soft px-3 py-2 text-[14px] font-semibold text-warning">
                {t('portal.sendFailed')}
              </div>
            )}
            <InstrumentForm inst={filling.inst} lang={lang} onSubmit={async (answers) => {
              // Answering a questionnaire is work, and the dialog simply closed — whether it had been
              // received or not. A failure used to leave the row outstanding with nothing said.
              setSendFailed(false);
              try {
                await call('POST', `/measures/${filling.id}`, { answers });
                setFilling(null);
                setThanks(true);
              } catch {
                setSendFailed(true);
              }
              reload();
            }} />
          </>
        )}
      </Dialog>
      {thanks && (
        <div role="status" className="surface pad-row flex items-center gap-3 text-[14px]">
          <span className="min-w-0 flex-1">{t('portal.measureThanks')}</span>
          <button type="button" onClick={() => setThanks(false)} className="flex-none pill px-3 py-1 text-[13px] font-semibold text-primary">{t('common.close')}</button>
        </div>
      )}
      <Dialog open={!!writing} onOpenChange={(o) => !o && setWriting(null)} title={writing ? t(`journal.kind.${writing}`) : ''} wide={writing === 'thought'}>
        {writing && <EntryForm kind={writing} prompt={about ?? prompt} plain={about !== null} onDone={() => setWriting(null)} />}
      </Dialog>
    </div>
  );
}

/**
 * Who this work is with, and when they meet next — one tile, because to the person it is one fact.
 *
 * No consumer product has this: a real human on the other side. The day of the meeting is the
 * figure, how far away it is sits beside it in words, and the person it is with closes the tile with
 * one way to write to them.
 */
function Meeting({ next, pack, goTo }: { next?: ScheduleRow; pack?: { left: number }; goTo: (tab: string) => void }) {
  const { t, lang } = useT();
  const { data } = usePortal();
  return (
    <section className="tile-tint flex h-full flex-col">
      {next ? (
        <button type="button" onClick={() => goTo('sessions')} className="pad group grid flex-1 content-start gap-3 text-left">
          <span className="flex items-center justify-between gap-2">
            <span className="label text-[12.5px] font-semibold text-text-2">{t('portal.nextMeeting')}</span>
            <span aria-hidden className="text-text-3 transition-transform group-hover:translate-x-0.5">→</span>
          </span>
          <span className="flex items-end gap-3">
            <span className="t-figure text-primary">{fmtDate(next.starts_at, lang, 'd')}</span>
            <span className="grid gap-0.5 pb-1.5 leading-tight">
              <span className="t-title">{fmtDate(next.starts_at, lang, 'MMMM')}</span>
              <span className="text-[15px] text-text-2">{fmtDate(next.starts_at, lang, 'EEEE')}, {fmtTime(next.starts_at, lang)}</span>
            </span>
          </span>
          <span className="flex flex-wrap items-center gap-1.5">
            {next.kind && <Chip>{t(`cal.kind.${next.kind}`)}</Chip>}
            {pack && <Chip>{t('portal.packageLeft', { count: pack.left })}</Chip>}
          </span>
        </button>
      ) : <div className="flex-1" />}
      <div className="pad flex items-center gap-3 border-t border-line">
        <Avatar name={data.therapist_name} size="md" />
        <div className="min-w-0 flex-1">
          <div className="truncate font-display text-[16px] font-bold">{data.therapist_name}</div>
          <div className="text-[13px] text-text-3">{t('chat.replyHours', { hours: data.reply_hours })}</div>
        </div>
        <Button variant="accent" size="sm" onClick={() => goTo('chat')}>
          {t('portal.write')}{data.messages_unread > 0 ? ` · ${data.messages_unread}` : ''}
        </Button>
      </div>
    </section>
  );
}

/** The last thing the person wrote, in their own hand — a way back into the journal from the day. */
function Lately({ onOpen }: { onOpen: () => void }) {
  const { t, lang } = useT();
  const { data } = usePortal();
  const e = data.journal.find((x) => x.text?.trim());
  if (!e) return null;
  return (
    <button type="button" onClick={onOpen} className="surface pad group grid h-full w-full content-start gap-2 text-left transition active:scale-[.995]">
      <span className="flex items-baseline justify-between gap-2">
        <span className="t-title">{t('portal.lately')}</span>
        <span className="text-[13px] font-semibold text-text-3">{fmtDate(e.at, lang, 'd MMMM')}</span>
      </span>
      <span className="line-clamp-4 whitespace-pre-wrap font-serif text-[18px] leading-relaxed text-text-2">{e.text}</span>
    </button>
  );
}

/**
 * Seven days, as they were — and each of them can be opened.
 *
 * It was a picture: seven dots on seven rails, and the whole tile one link to somewhere else. Taras
 * (2026-09-22) wanted it to answer the hand. Every day is a control now: point at one, or walk them
 * with the arrow keys, and the tile says what that day was — the word for the mood, the note that was
 * left with it, whether anything was written. The days are joined by a line, because a week is a
 * movement and not seven separate facts; today, while it is still empty, is where the check-in opens.
 *
 * The mood is still a position read against the person's own usual level, never against the ceiling
 * of the scale, and a day with no check-in shows its rail and no marker: nothing is invented for it.
 */
function Week({ onOpen }: { onOpen: () => void }) {
  const { t, lang } = useT();
  const { data, today } = usePortal();
  const [picked, setPicked] = useState<string | null>(null);

  const days: string[] = [];
  for (let i = 6; i >= 0; i--) days.push(shiftDay(today, -i));

  const byDay = new Map<string, { moods: number[]; note: string; tags: string[] }>();
  data.checkins.forEach((c) => {
    const key = dayInZone(new Date(c.at));
    const d = byDay.get(key) ?? { moods: [], note: '', tags: [] };
    d.moods.push(c.mood); if (c.note) d.note = c.note; if (c.tags?.length) d.tags = c.tags;
    byDay.set(key, d);
  });
  const wrote = new Map<string, string>();
  data.journal.forEach((e) => { const k = dayInZone(new Date(e.at)); if (!wrote.has(k) && e.text?.trim()) wrote.set(k, e.text); });

  const mean = (d: string) => { const xs = byDay.get(d)?.moods; return xs?.length ? xs.reduce((a, b) => a + b, 0) / xs.length : null; };
  const week = days.map((d) => ({ day: d, mean: mean(d) }));
  const known = week.filter((d) => d.mean !== null);
  // a week with nothing in it is seven empty rails, which is a picture of nothing: not drawn at all
  if (!known.length) return null;
  // the latest day that has something in it is the one the tile opens on
  const at = picked ?? [...known].reverse()[0]?.day ?? today;

  const earlier = data.checkins
    .filter((c) => { const k = dayInZone(new Date(c.at)); return k < days[0] && k >= shiftDay(days[0], -30); })
    .map((c) => c.mood);
  const usual = earlier.length >= 4 ? earlier.reduce((a, b) => a + b, 0) / earlier.length : null;

  // the window follows the data and is slid back inside 1–5, never truncated (see the first version)
  const vals = known.map((d) => d.mean as number).concat(usual === null ? [] : [usual]);
  let lo = vals.length ? Math.min(...vals) - 0.4 : 2, hi = vals.length ? Math.max(...vals) + 0.4 : 4;
  if (hi - lo < 1.6) { const mid = (hi + lo) / 2; lo = mid - 0.8; hi = mid + 0.8; }
  if (lo < 1) { hi += 1 - lo; lo = 1; }
  if (hi > 5) { lo -= hi - 5; hi = 5; }
  lo = Math.max(1, lo); hi = Math.min(5, hi);
  const H = 96, PAD = 12;
  const y = (v: number) => PAD + (1 - (v - lo) / Math.max(0.1, hi - lo)) * (H - PAD * 2);
  const x = (i: number) => ((i + 0.5) / 7) * 100;

  // one line through the days that have a value; a gap stays a gap
  const path = known.map((d) => `${x(days.indexOf(d.day))},${y(d.mean as number)}`);
  const sel = byDay.get(at), selMean = mean(at);
  const move = (e: React.KeyboardEvent) => {
    const step = e.key === 'ArrowLeft' ? -1 : e.key === 'ArrowRight' ? 1 : 0;
    if (!step) return;
    e.preventDefault();
    const i = Math.max(0, Math.min(6, days.indexOf(at) + step));
    setPicked(days[i]);
    (e.currentTarget.querySelector(`[data-day="${days[i]}"]`) as HTMLElement | null)?.focus();
  };

  return (
    <section className="surface pad flex h-full flex-col gap-3">
      <div className="flex items-baseline justify-between gap-2">
        <h2 className="t-title m-0">{t('portal.week')}</h2>
        <button type="button" onClick={onOpen} className="group text-[13.5px] text-text-3 transition-colors hover:text-text-2">
          {t('portal.record.progress')} <span aria-hidden className="inline-block transition-transform group-hover:translate-x-0.5">→</span>
        </button>
      </div>

      <div role="group" aria-label={t('portal.week')} onKeyDown={move} className="relative">
        <svg aria-hidden viewBox={`0 0 100 ${H}`} preserveAspectRatio="none" className="absolute inset-x-0 top-0 w-full" style={{ height: H }}>
          {usual !== null && <line x1="0" x2="100" y1={y(usual)} y2={y(usual)} stroke="var(--line-strong)" strokeDasharray="1.2 1.6" vectorEffect="non-scaling-stroke" />}
          {path.length > 1 && <polyline points={path.join(' ')} fill="none" stroke="var(--primary)" strokeOpacity=".45" strokeWidth="2" strokeLinejoin="round" strokeLinecap="round" vectorEffect="non-scaling-stroke" />}
        </svg>
        <div className="relative grid grid-cols-7">
          {week.map((d) => {
            const on = d.day === at, isToday = d.day === today;
            return (
              <button key={d.day} type="button" data-day={d.day} tabIndex={on ? 0 : -1} aria-pressed={on}
                onMouseEnter={() => setPicked(d.day)} onFocus={() => setPicked(d.day)} onClick={() => setPicked(d.day)}
                aria-label={`${fmtDate(d.day, lang, 'EEEE, d MMMM')}${d.mean === null ? '' : `: ${t(`mood.${Math.round(d.mean)}`)}`}`}
                className={clsx('group/day relative grid justify-items-center outline-none transition-colors surface-2', on && 'bg-panel-2')}>
                <span className="relative block w-full" style={{ height: H }}>
                  <span className={clsx('absolute inset-y-2 left-1/2 w-0.5 -translate-x-1/2 pill', on ? 'bg-line-strong' : 'bg-panel-3')} />
                  {d.mean !== null && (
                    <span className={clsx('absolute left-1/2 -translate-x-1/2 -translate-y-1/2 pill bg-primary transition-all',
                      on ? 'h-4 w-4 ring-4 ring-primary-soft' : 'h-3 w-3 group-hover/day:h-4 group-hover/day:w-4')}
                      style={{ top: y(d.mean) }} />
                  )}
                </span>
                <span className={clsx('pb-2 pt-1 text-[12px]', isToday ? 'font-bold text-text' : on ? 'text-text-2' : 'text-text-3')}>
                  {weekdayShort(t, new Date(`${d.day}T12:00:00`).getDay())}
                </span>
              </button>
            );
          })}
        </div>
        {usual !== null && <span className="label pointer-events-none absolute right-0 bg-panel pl-1 text-[10px] font-semibold text-text-3" style={{ top: y(usual) - 7 }}>{t('portal.weekUsual')}</span>}
      </div>

      {/* what the chosen day was — in the person's own words where they left any */}
      <div aria-live="polite" className="surface-2 mt-auto grid min-h-[64px] content-center gap-0.5 bg-panel-2 px-3.5 py-2.5">
        <span className="flex items-baseline gap-2">
          <span className="font-display text-[15px] font-bold">{at === today ? t('common.today') : fmtDate(at, lang, 'EEEE')}</span>
          <span className="text-[13px] text-text-3">{fmtDate(at, lang, 'd MMMM')}</span>
          {selMean !== null && <span className="ml-auto text-[14px] font-semibold text-primary">{MOOD[Math.round(selMean)]} {t(`mood.${Math.round(selMean)}`)}</span>}
        </span>
        <span className="line-clamp-2 text-[14px] text-text-2">
          {sel?.note || wrote.get(at) || (sel?.tags.length ? sel.tags.map((tg) => tagLabel(t, tg)).join(' · ') : selMean === null ? t('portal.weekEmpty') : '')}
        </span>
      </div>
    </section>
  );
}

/**
 * A day, n days away. The week strip needs one month back and nothing else does.
 *
 * Built by hand rather than through `toISOString`, which is UTC: the string went in as a local noon
 * and came out as a UTC date, so a browser far enough east of Greenwich got a window one day wide of
 * the one it was comparing against — and the other end of that comparison comes from the practice's
 * zone, not the browser's.
 */
function shiftDay(day: string, by: number): string {
  const d = new Date(`${day}T12:00:00`);
  d.setDate(d.getDate() + by);
  const m = `${d.getMonth() + 1}`.padStart(2, '0');
  const dd = `${d.getDate()}`.padStart(2, '0');
  return `${d.getFullYear()}-${m}-${dd}`;
}

/**
 * The connected app, as the person's own work rather than as a product.
 *
 * It said «Polaris Atlas» in nineteen-pixel bold, and under it «Ваші щоденні звички, марафон і
 * календар днів — тут, у вашому просторі». Neither line is data. The first is a brand: somebody in
 * therapy has no relationship with «Polaris Atlas», they have a marathon they are on the twelfth day
 * of. The second is the interface explaining itself, which this product does nowhere else.
 *
 * So the card says what is true about today, in the words the person would use, and the app's name
 * sits where a publisher's name sits. No percentage: a figure out of a hundred on the screen of
 * somebody's day is a mark, and it is read as one — adherence stays in the therapist's cabinet.
 */
function AppCard({ app, onOpen }: { app: ReturnType<typeof usePortal>['data']['apps'][number]; onOpen: () => void }) {
  const { t, lang } = useT();
  // Drawn from the card the app describes, in the app's own words. It used to be assembled here from
  // `program.day` and `program.length` with LYRA's own «День N з M» — true of a marathon, and of
  // nothing else an app might be. The old shape is still read, for an app that has not caught up.
  const fill = (tpl: string | undefined, v: Record<string, number>) => (tpl ?? '').replace(/\{(\w+)\}/g, (_, k: string) => String(v[k] ?? ''));
  const p = app.program;
  const card = app.card ?? (p ? {
    title: p.name,
    step: { at: p.day, of: p.length, label: { uk: t('methods.run.day', { day: '{at}', days: '{of}' }), en: t('methods.run.day', { day: '{at}', days: '{of}' }) } },
    today: p.today && { ...p.today, label: { uk: t('portal.appToday', { done: '{done}', total: '{required}' }), en: t('portal.appToday', { done: '{done}', total: '{required}' }) } },
  } : null);
  // the programme is the thing; the app is where it lives
  const title = card?.title || app.tab || app.name;
  const at = card?.step?.at ?? 0, of = Math.min(card?.step?.of ?? 0, 120);
  return (
    <button type="button" onClick={onOpen}
      className="surface pad group relative flex h-full w-full flex-col gap-3 overflow-hidden text-left transition active:scale-[.995]">
      <span aria-hidden className="pointer-events-none absolute -right-12 -top-20 h-56 w-56 pill opacity-80 blur-2xl transition-opacity group-hover:opacity-100"
        style={{ background: 'radial-gradient(closest-side, var(--glow-1), transparent)' }} />
      <span className="relative flex items-center justify-between gap-2">
        {/* where a publisher's name goes, not where a title goes */}
        <span className="label inline-flex items-center gap-1.5 text-[12.5px] font-semibold text-text-2"><IconApp size={15} active className="text-primary" />{app.name}</span>
        <span aria-hidden className="text-text-3 transition-transform group-hover:translate-x-0.5">→</span>
      </span>
      <span className="relative grid gap-1">
        <span className="t-title">{title}</span>
        <span className="text-[15px] tabular-nums text-text-2">
          {card?.step ? fill(card.step.label?.[lang] ?? card.step.label?.uk, { at: card.step.at, of: card.step.of }) : t('portal.appNotStarted')}
        </span>
      </span>
      {/* The programme as its own days, one mark each: what is behind, where today is, what is left.
          A ring said «two thirds»; this says «fourteen of these, and here you are». No percentage. */}
      {of > 0 && (
        // in weeks when the programme is made of them: seven to a row reads as a calendar, and no
        // mark is left alone on a line of its own
        <span aria-hidden className={clsx('relative mt-1', of % 7 === 0 && of <= 56 ? 'grid grid-cols-7 justify-items-start gap-y-2' : 'flex flex-wrap gap-[6px]')}>
          {Array.from({ length: of }, (_, i) => (
            <span key={i} className={clsx('h-3 w-3 pill',
              i + 1 < at ? 'bg-primary' : i + 1 === at ? 'bg-primary ring-4 ring-primary-soft' : 'bg-panel-3')} />
          ))}
        </span>
      )}
      {card?.today && card.today.required > 0 && (
        <span className="relative mt-auto text-[13.5px] tabular-nums text-text-3">
          {fill(card.today.label?.[lang] ?? card.today.label?.uk, { done: card.today.done, required: card.today.required })}
        </span>
      )}
      {app.status === 'grace' && app.days_left != null && (
        <span className={clsx('surface-2 relative mt-3 flex items-center gap-2 bg-warning-soft px-3 py-2 text-[13px] font-semibold text-warning')}>
          {t('portal.appGrace', { days: app.days_left })} · {t('portal.appKeep')}
        </span>
      )}
    </button>
  );
}
