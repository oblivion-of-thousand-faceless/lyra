// "Сесії" — the schedule, from the client's side.
//
// Until now a client saw one line, "next meeting", and had no way to ask for a different time except
// by writing a message someone then had to read and act on by hand (Taras, 2026-09-19: "Де мій
// календар, в якому я можу запропонувати перетунути якийсь сеанс?").
//
// The policy is what makes this usable rather than decorative, and it is Jane's model: the practice
// sets a window; inside it the same button moves the meeting, outside it the button asks. The deadline
// is written on every meeting in words, so nobody has to work out which of the two will happen — and
// the block of sessions already paid for sits at the top, because "how many do I have left" is the
// second question anybody has about a schedule.
import { useEffect, useRef, useState } from 'react';
import { flushSync } from 'react-dom';
import { clsx } from 'clsx';
import { useT } from '../lib/i18n';
import { fmtDate, fmtDateTime, fmtRelativeDay, fmtTime } from '../lib/format';
import { dayInZone, fromZone, inZone, useMinute } from '../lib/tz';
import { Card, CardHeader, Chip, EmptyState } from '../components/ui/Card';
import { Button } from '../components/ui/Button';
import { Dialog } from '../components/ui/Dialog';
import { Field, Input, Textarea } from '../components/ui/Field';
import { IconFile, IconOut, IconSessions } from '../components/icons/Icons';
import { measureLabel } from '../lib/measures';
import { Avatar } from '../components/ui/Avatar';
import { ambientBurst } from './ambient/Ambient';
import { base, call, usePortal } from './api';

type Row = {
  id: number; starts_at: string; ends_at: string; status: string; kind: string; location: string;
  self_change_until: string | null; can_change: boolean;
  request?: { id: number; kind: string; proposed_at: string; note: string };
};

export function SessionsTab({ onWrite }: { onWrite: () => void }) {
  const { t, lang } = useT();
  const { data, reload } = usePortal();
  useMinute();
  const s = data.schedule;
  const [asking, setAsking] = useState<{ row: Row; kind: 'reschedule' | 'cancel' } | null>(null);
  // A change the policy let through happens at once — the calendar moves and the dialog closes. A
  // *request* could be withdrawn and the thing that actually changed something could not, which is
  // backwards: the same strip the journal and the check-in give back, for the same eight seconds.
  const [moved, setMoved] = useState<{ id: number; from: string; seen: string } | null>(null);
  const [failed, setFailed] = useState(false);
  const undoTimer = useRef<number | null>(null);
  useEffect(() => () => { if (undoTimer.current) window.clearTimeout(undoTimer.current); }, []);
  const rememberMove = (id: number, from: string, seen: string) => {
    if (undoTimer.current) window.clearTimeout(undoTimer.current);
    setMoved({ id, from, seen });
    undoTimer.current = window.setTimeout(() => setMoved(null), 8000);
  };
  const undoMove = () => {
    if (!moved) return;
    if (undoTimer.current) window.clearTimeout(undoTimer.current);
    const it = moved;
    // The strip is taken away and the focus handed on before the request goes out: the control a
    // person just pressed has unmounted, and a keyboard reader would otherwise be dropped to the top
    // of the document to tab its way back. `flushSync` is what makes the successor exist in time.
    setFailed(false);
    flushSync(() => setMoved(null));
    document.getElementById('portal-next-meeting')?.focus();
    void (async () => {
      try {
        await call('POST', `/appointments/${it.id}/change`,
          { kind: 'reschedule', proposed_at: it.from, seen_starts_at: it.seen, note: '' });
      } catch {
        // Never silently. A bare catch here meant the meeting stayed where it had been dragged while
        // the strip said «Повернути» and then vanished — the person watched the undo work and it had
        // not. If the server refuses, the screen says so and the card below shows where the meeting
        // actually is.
        setFailed(true);
      }
      await reload();
    })();
  };
  const next = s.upcoming[0];
  const withdraw = async (id: number) => {
    try { await call('DELETE', `/appointments/requests/${id}`); } catch { /* it is already gone */ }
    await reload();
  };

  return (
    <div className="grid gap-6 sm:gap-8">
      {failed && (
        <div role="alert" className="slide-up flex items-center gap-3 rounded-card border border-danger-soft bg-danger-soft px-4 py-2.5 text-[14px] text-danger">
          <span className="min-w-0 flex-1">{t('portal.undoFailed')}</span>
          <button type="button" onClick={() => setFailed(false)}
            className="flex-none pill px-3 py-1 text-[13px] font-semibold hover:bg-panel">{t('common.close')}</button>
        </div>
      )}

      {moved && (
        <div role="status" className="slide-up flex items-center gap-3 rounded-card border border-line bg-panel-2 px-4 py-2.5 text-[14px]">
          <span className="min-w-0 flex-1">{t('portal.sessionMovedOk')}</span>
          {/* focus follows the action, both ways: `autoFocus` brings it here when the strip appears,
              and the click below hands it to the meeting that came back — otherwise the strip
              unmounts under the cursor and a keyboard reader is dropped to the top of the document */}
          <button type="button" autoFocus
            onClick={undoMove}
            className="flex-none pill px-3 py-1 text-[13px] font-semibold text-primary hover:bg-panel">{t('portal.undo')}</button>
        </div>
      )}

      <h1 className="sr-only">{t('portal.tab.sessions')}</h1>
      <div className="bento">
        {/* The hour in words across the top; under it two columns filled from the top — every meeting
            on the left, the ticket and what belongs to it on the right. */}
        <div className="md:col-span-6 xl:col-span-12">
        <header data-ambient-clear className="grid gap-3 px-1 pt-1 sm:pt-3">
          <div className="label text-[13px] font-semibold text-text-2">{next ? t('portal.nextMeeting') : t('portal.tab.sessions')}</div>
          <p id="portal-next-when" className="t-display m-0">
            {next ? whenWords(next.starts_at, lang, t) : t('portal.noSessions')}
          </p>
          <div className="text-[17px] text-text-2 xl:text-[19px]">{next ? awayWords(next.starts_at, t) : t('portal.noSessionsHint')}</div>
        </header>
        </div>
        {/* below 1200 the two columns fall into one, and then the ticket goes before the list: the next
            meeting is what the place is for, and it was arriving after twenty past ones (Taras, 2026-09-22) */}
        <div className="bento-col order-2 md:col-span-6 xl:order-none xl:col-span-7">
        {/* every meeting, in one place: what is coming and what has been */}
        <Meetings upcoming={s.upcoming} past={s.past} policy={s}
          onAsk={(row, kind) => setAsking({ row, kind })} onWrite={onWrite} onWithdraw={withdraw} />
        </div>

        {/* the meeting as a ticket, and the one tile here that carries colour */}
        <div className="bento-col order-1 md:col-span-6 xl:order-none xl:col-span-5">
          {next ? (
            <section id="portal-next-meeting" tabIndex={-1} className="tile-feat flex min-h-[260px] flex-col outline-none">
              <div className="pad flex flex-1 items-center gap-5 sm:gap-7">
                <div className="grid flex-none justify-items-center leading-none">
                  <span className="label feat-2 text-[13px] font-semibold">{fmtDate(next.starts_at, lang, 'EEE')}</span>
                  <span className="t-figure">{fmtDate(next.starts_at, lang, 'd')}</span>
                  <span className="feat-2 mt-1 text-[14px]">{fmtDate(next.starts_at, lang, 'MMMM')}</span>
                </div>
                <div className="min-w-0 flex-1 border-l border-dashed border-[color-mix(in_oklab,var(--feat-ink)_35%,transparent)] pl-5 sm:pl-7">
                  <div className="t-title tabular-nums">{fmtTime(next.starts_at, lang)}–{fmtTime(next.ends_at, lang)}</div>
                  <div className="feat-2 mt-1 text-[15px]">{next.kind ? t(`cal.kind.${next.kind}`) : ''}</div>
                  <div className="mt-4 flex items-center gap-2.5">
                    <Avatar name={data.therapist_name} size="md" />
                    <div className="min-w-0 truncate font-display text-[16px] font-bold">{data.therapist_name}</div>
                  </div>
                  {/* an online session whose "where" is a link is a link: copying an address out of a line of
                      text and into a browser is not what a person does five minutes before their hour */}
                  {next.location && (/^https?:\/\//.test(next.location)
                    ? <a href={next.location} target="_blank" rel="noreferrer" className="btn-feat mt-4"><IconOut size={15} />{t('portal.join')}</a>
                    : <div className="feat-2 mt-3 text-[14px]">{next.location}</div>)}
                </div>
              </div>
              <div className="pad border-t border-dashed border-[color-mix(in_oklab,var(--feat-ink)_28%,transparent)] [&>div]:mt-0">
                <Actions row={next} policy={s} onAsk={(kind) => setAsking({ row: next, kind })} onWrite={onWrite} onWithdraw={withdraw} feat />
              </div>
            </section>
          ) : <Card><EmptyState icon={<IconSessions size={30} />} title={t('portal.noSessions')} hint={t('portal.noSessionsHint')} /></Card>}
          {next && <Bring since={s.past.find((r) => r.status === 'held')?.starts_at} />}
          {/* the block that was paid for: the second question anybody has about a schedule */}
          <Packages rows={s.packages} />
          {/* what the therapist sent lives next to the meetings it came from, not inside a private diary */}
          <Materials />
        </div>
      </div>

      <AskDialog asking={asking} onClose={() => setAsking(null)}
        onMoved={rememberMove}
        onDone={async () => { setAsking(null); await reload(); }} />
    </div>
  );
}

/** «У пʼятницю о 16:00» — the way it would be said aloud. Past a week out, the date says it better. */
function whenWords(iso: string, lang: 'uk' | 'en', t: (k: string, v?: Record<string, string | number>) => string) {
  const days = daysAway(iso);
  const time = fmtTime(iso, lang);
  if (days <= 1) return t('when.at', { day: fmtRelativeDay(iso, lang, t), time });
  if (days < 7) return t('when.at', { day: t(`when.on.${inZone(new Date(iso)).getDay()}`), time });
  return t('when.at', { day: fmtDate(iso, lang, 'd MMMM'), time });
}

function awayWords(iso: string, t: (k: string, v?: Record<string, string | number>) => string) {
  const days = daysAway(iso);
  if (days <= 0) {
    const hours = Math.round((Date.parse(iso) - Date.now()) / 3600e3);
    return hours >= 1 ? t('when.inHours', { count: hours }) : t('when.soon');
  }
  return t('when.inDays', { count: days });
}

/** Whole calendar days between today and that moment, both in the practice's zone. */
function daysAway(iso: string) {
  const a = Date.parse(`${dayInZone(new Date(iso))}T12:00:00Z`), b = Date.parse(`${dayInZone()}T12:00:00Z`);
  return Math.round((a - b) / 86400000);
}

/**
 * What to bring.
 *
 * The hour itself is fifty minutes, and the week before it is where the material is. A line noted
 * here when it happens is a line that is not lost by Friday — and the therapist reads it before the
 * meeting, because it is an ordinary journal entry with one tag: no new kind of record, nothing new
 * to export, and nothing here that the journal does not already show.
 */
function Bring({ since }: { since?: string }) {
  const { t, lang } = useT();
  const { data, reload } = usePortal();
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  const box = useRef<HTMLDivElement>(null);
  const mine = data.journal.filter((e) => e.tags.includes('session') && (!since || e.at > since)).reverse();
  const save = async () => {
    if (!text.trim()) return;
    setBusy(true);
    try {
      await call('POST', '/journal', { kind: 'journal', text, tags: ['session'], private_entry: false });
      ambientBurst(box.current);
      setText(''); await reload();
    } catch { /* the text stays where it is */ }
    setBusy(false);
  };
  return (
    <Card className="pad">
      <div ref={box} className="font-serif text-[22px] italic leading-snug xl:text-[26px]">{t('portal.bring.title')}</div>
      {mine.length > 0 && (
        <ul className="m-0 mt-3 grid list-none gap-2 p-0">
          {mine.map((e) => (
            <li key={e.id} className="flex items-baseline gap-2.5 text-[15px]">
              <span aria-hidden className="h-1.5 w-1.5 flex-none -translate-y-[2px] pill bg-primary" />
              <span className="min-w-0 flex-1 whitespace-pre-wrap">{e.text}</span>
              <span className="flex-none text-[12px] text-text-3">{fmtDate(e.at, lang, 'd MMM')}</span>
            </li>
          ))}
        </ul>
      )}
      <form className="mt-3 flex items-end gap-2" onSubmit={(e) => { e.preventDefault(); void save(); }}>
        <Textarea rows={1} value={text} onChange={(e) => setText(e.target.value)}
          placeholder={t('portal.bring.placeholder')} aria-label={t('portal.bring.title')} className="min-w-0 flex-1 resize-none" />
        <Button type="submit" variant="primary" loading={busy} disabled={!text.trim()}>{t('portal.bring.add')}</Button>
      </form>
    </Card>
  );
}

/**
 * Every meeting, in one list.
 *
 * The screen showed the next one and then, in a narrow side card, six dates of the past — and nothing
 * that answered «which sessions do I have?» (Taras, 2026-09-22). This is that list: what is coming on
 * top with what can be done about each, what has been underneath, month by month, and a switch for
 * somebody who only wants one half.
 */
function Meetings({ upcoming, past, policy, onAsk, onWrite, onWithdraw }: {
  upcoming: Row[]; past: Row[]; policy: { self_change: boolean };
  onAsk: (row: Row, k: 'reschedule' | 'cancel') => void; onWrite: () => void; onWithdraw: (id: number) => void;
}) {
  const { t, lang } = useT();
  const [show, setShow] = useState<'all' | 'upcoming' | 'past'>('all');
  const rows = [
    ...(show !== 'past' ? upcoming.map((r) => ({ r, ahead: true })) : []),
    ...(show !== 'upcoming' ? past.map((r) => ({ r, ahead: false })) : []),
  ];
  let month = '';
  return (
    <Card className="h-full overflow-hidden">
      <div className="pad-head pad-x flex flex-wrap items-center justify-between gap-3">
        <h2 className="t-title m-0">{t('portal.meetings')}</h2>
        <div className="flex gap-1">
          {(['all', 'upcoming', 'past'] as const).map((k) => (
            <button key={k} type="button" aria-pressed={show === k} onClick={() => setShow(k)}
              className={clsx('pill px-3.5 py-1.5 text-[13.5px] font-semibold transition-colors',
                show === k ? 'bg-cta text-cta-ink' : 'bg-panel-2 text-text-2 hover:bg-panel-3')}>
              {t(`portal.meetings.${k}`)}{k === 'upcoming' ? ` · ${upcoming.length}` : k === 'past' ? ` · ${past.length}` : ''}
            </button>
          ))}
        </div>
      </div>
      {rows.length === 0 && <div className="pad text-[15px] text-text-3">{t('portal.meetings.none')}</div>}
      <ol className="m-0 list-none p-0">
        {rows.map(({ r, ahead }, i) => {
          // where what is coming ends and what has been begins: the line a person is standing on
          const turn = show === 'all' && !ahead && i > 0 && rows[i - 1].ahead;
          if (turn) month = '';
          const m = fmtDate(r.starts_at, lang, 'LLLL yyyy');
          const head = m !== month; month = m;
          return (
            <li key={r.id}>
              {turn && (
                <div className="flex items-center gap-3 border-t border-line pad-x py-3">
                  <span className="h-px flex-1 bg-primary/40" />
                  <span className="label text-[12.5px] font-semibold text-primary">{t('common.today')}</span>
                  <span className="h-px flex-1 bg-primary/40" />
                </div>
              )}
              {head && <div className="label pad-x bg-panel-2 py-2 text-[12.5px] font-semibold text-text-2">{m}</div>}
              <div className="pad-row flex flex-wrap items-center gap-x-4 gap-y-2 border-t border-line">
                <span className={clsx('grid h-14 w-14 flex-none content-center justify-items-center leading-none surface-2',
                  ahead ? 'bg-primary-soft text-primary' : 'bg-panel-2 text-text-2')}>
                  <span className="font-display text-[22px] font-extrabold tabular-nums">{fmtDate(r.starts_at, lang, 'd')}</span>
                  <span className="mt-0.5 text-[11px] font-semibold">{fmtDate(r.starts_at, lang, 'EEE')}</span>
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block font-display text-[16px] font-bold tabular-nums">{fmtTime(r.starts_at, lang)}–{fmtTime(r.ends_at, lang)}</span>
                  <span className="block text-[13.5px] text-text-3">
                    {fmtDate(r.starts_at, lang, 'EEEE')}{r.kind ? ` · ${t(`cal.kind.${r.kind}`)}` : ''}
                  </span>
                </span>
                {/* a meeting the therapist has not marked yet says nothing: «заплановано» on a date
                    that has already gone by reads as a mistake, and it is the therapist's to make */}
                {!ahead && r.status !== 'planned' && (
                  <Chip tone={r.status === 'held' ? 'ok' : 'neutral'}>{t(`cal.status.${r.status}`)}</Chip>
                )}
                {ahead && (
                  <span className="[&>div]:mt-0">
                    <Actions row={r} policy={policy} onAsk={(kind) => onAsk(r, kind)} onWrite={onWrite} onWithdraw={onWithdraw} compact quiet />
                  </span>
                )}
              </div>
            </li>
          );
        })}
      </ol>
    </Card>
  );
}

/** What is left of the block, as a bar rather than a sentence: a count is read in one glance. */
function Packages({ rows }: { rows: { id: number; total: number; used: number; left: number; note: string; expires_on: string | null }[] }) {
  const { t, lang } = useT();
  // a block with nothing left in it is not a block: the card used to render whenever the client had
  // ever bought one, and a person who had used every session got an empty padded box at the top
  const live = rows.filter((p) => p.left > 0 || p.used < p.total);
  if (!live.length) return null;
  return (
    <Card className="pad">
      <div className="stack">
        {live.map((p) => (
          <div key={p.id}>
            <div className="flex flex-wrap items-baseline justify-between gap-x-3">
              <span className="font-display text-[15px] font-bold">{t('portal.packageLeft', { count: p.left })}</span>
              <span className="text-[13px] tabular-nums text-text-3">{t('portal.packageOf', { used: p.used, total: p.total })}</span>
            </div>
            <div className="mt-2 flex gap-1" role="img" aria-label={t('portal.packageOf', { used: p.used, total: p.total })}>
              {Array.from({ length: p.total }, (_, i) => (
                // the block is its own sessions in order: a spent one goes pale, the ones still
                // owed stay solid. `data-ink` keeps them visible where the system paints every
                // background the same colour
                <span key={i} data-ink className={clsx('h-2 min-w-0 flex-1 pill', i < p.used ? 'bg-line-strong' : 'bg-primary')} />
              ))}
            </div>
            {(p.note || p.expires_on) && (
              <div className="mt-1.5 text-[13px] text-text-3">
                {[p.note, p.expires_on ? t('portal.packageUntil', { date: fmtDate(p.expires_on, lang) }) : ''].filter(Boolean).join(' · ')}
              </div>
            )}
          </div>
        ))}
      </div>
    </Card>
  );
}

/**
 * The two controls, and the one line that says what they will do. The wording changes with the
 * deadline rather than the buttons disappearing: a control that vanishes teaches nothing.
 */
function Actions({ row, policy, onAsk, onWrite, onWithdraw, compact, quiet, feat }: {
  row: Row; policy: { self_change: boolean }; onAsk: (k: 'reschedule' | 'cancel') => void;
  onWrite: () => void; onWithdraw: (id: number) => void; compact?: boolean;
  /** In a list, the deadline is said once at the top rather than on every row. */
  quiet?: boolean;
  /** On the featured tile: the tile's own buttons and its quieter ink. */
  feat?: boolean;
}) {
  const { t, lang } = useT();
  if (row.request) {
    return (
      <div className={clsx('flex flex-wrap items-center gap-2', compact ? 'mt-1.5' : 'mt-4')}>
        <Chip tone="warn">{t(`portal.asked.${row.request.kind}`)}</Chip>
        {row.request.proposed_at && <span className="text-[13px] text-text-3">{fmtDateTime(row.request.proposed_at, lang)}</span>}
        {/* an ask that cannot be taken back makes people write a message to cancel the message */}
        <Button size="sm" variant="ghost" onClick={() => onWithdraw(row.request!.id)}>{t('portal.withdraw')}</Button>
      </div>
    );
  }
  if (!policy.self_change) {
    return (
      <div className={clsx(compact ? 'mt-1.5' : 'mt-4')}>
        {feat ? <button type="button" className="btn-feat" onClick={onWrite}>{t('portal.askTherapist')}</button> : null}
        <Button className={feat ? 'hidden' : undefined} variant="ghost" size={compact ? 'sm' : 'md'} onClick={onWrite}>{t('portal.askTherapist')}</Button>
      </div>
    );
  }
  return (
    <div className={clsx('flex flex-wrap items-center gap-2', compact ? 'mt-1.5' : 'mt-4')}>
      {feat ? (
        <>
          <button type="button" className="btn-feat" onClick={() => onAsk('reschedule')}>{row.can_change ? t('portal.move') : t('portal.askMove')}</button>
          <button type="button" className="btn-feat-ghost" onClick={() => onAsk('cancel')}>{row.can_change ? t('portal.cancelSession') : t('portal.askCancel')}</button>
        </>
      ) : (
        <>
          <Button variant={compact ? 'ghost' : 'accent'} size={compact ? 'sm' : 'md'} onClick={() => onAsk('reschedule')}>
            {row.can_change ? t('portal.move') : t('portal.askMove')}
          </Button>
          <Button variant="ghost" size={compact ? 'sm' : 'md'} onClick={() => onAsk('cancel')}>
            {row.can_change ? t('portal.cancelSession') : t('portal.askCancel')}
          </Button>
        </>
      )}
      {row.self_change_until && !quiet && (
        <span className={clsx('text-[13px]', feat ? 'feat-2' : 'text-text-3')}>
          {row.can_change
            ? t('portal.changeUntil', { date: fmtDateTime(row.self_change_until, lang) })
            : t('portal.changeClosed')}
        </span>
      )}
      {quiet && !row.can_change && <span className="text-[13px] text-text-3">{t('portal.changeClosed')}</span>}
    </div>
  );
}

/** Documents and the questionnaires that were filled in: what came from the therapist. */
function Materials() {
  const { t, lang } = useT();
  const { data } = usePortal();
  if (!data.documents.length && !data.measures.length) return null;
  return (
    <Card>
      <CardHeader title={t('portal.materials')} />
      <div className="divide-y divide-line">
        {data.documents.map((d) => (
          <a key={`d${d.id}`} href={`${base}/documents/${d.id}`} className="pad-row flex items-center gap-3 transition-colors hover:bg-panel-2">
            <IconFile size={18} className="text-text-3" />
            <span className="min-w-0 flex-1 truncate font-medium">{d.filename}</span>
            <span className="flex-none text-[12px] text-text-3">{(d.size / 1024).toFixed(0)} KB</span>
          </a>
        ))}
        {/* a questionnaire came back as «GAD7 … 6»: the instrument's code, and a number whose scale
            only the therapist knows. The person filled it in — they get the word for what it says */}
        {data.measures.slice(0, 8).map((m) => (
          <div key={`m${m.id}`} className="pad-row flex items-center gap-3">
            <span className="min-w-0 flex-1 truncate text-[14px] font-medium">{measureLabel(t, m)}</span>
            <span className="flex-none text-[13px] text-text-3">{fmtDate(m.filled_at, lang)}</span>
          </div>
        ))}
      </div>
    </Card>
  );
}

/**
 * Asking, or doing. The dialog does not promise which — the server answers with what happened.
 *
 * And it offers hours the therapist actually has free. A bare date field made the client guess into a
 * void and the therapist answer "not then" by hand, which is the message they were already writing,
 * only with more steps. Times only ever leave the practice: an hour that is taken is simply absent.
 */
/**
 * A time typed into «Інший час» is a time on the practice's clock, like every hour offered above it.
 * `new Date('2026-09-28T09:00')` reads the browser's, so a client sitting in another country asked
 * for an hour their therapist does not have.
 */
function proposedInstant(wallClock: string): string {
  return fromZone(wallClock);
}

function AskDialog({ asking, onClose, onDone, onMoved }: {
  asking: { row: Row; kind: 'reschedule' | 'cancel' } | null; onClose: () => void; onDone: () => void;
  /** Told only when the change actually happened, so the screen above can offer it back. */
  onMoved: (id: number, from: string, seen: string) => void;
}) {
  const { t, lang } = useT();
  const [when, setWhen] = useState('');
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  // which refusal, if any: the dialog stays open and says so
  const [refused, setRefused] = useState<string | null>(null);
  const [slots, setSlots] = useState<string[]>([]);
  const [own, setOwn] = useState(false);
  const [day, setDay] = useState(0);
  const row = asking?.row;
  const immediate = !!row?.can_change;

  useEffect(() => {
    if (!asking || asking.kind !== 'reschedule') return;
    setWhen(''); setOwn(false); setDay(0);
    call<string[]>('GET', '/slots').then(setSlots).catch(() => setSlots([]));
  }, [asking]);

  // The hours, by day — and the day it opens on is the one the meeting is already in, so that "later"
  // is expressible at all. Opening on the first free day meant every offer was earlier than the
  // meeting being moved, which is the one thing nobody wants to ask for.
  const days = Object.entries(slots.reduce<Record<string, string[]>>((acc, iso) => {
    (acc[iso.slice(0, 10)] ??= []).push(iso);
    return acc;
  }, {}));
  const startAt = days.findIndex(([d]) => row && d >= row.starts_at.slice(0, 10));
  const page = Math.min(days.length - 1, Math.max(0, startAt + day));
  // a fully booked practice has no free day on or after this meeting: then the list is not an offer
  // at all, and the person types a time instead of being shown hours that are all earlier than the
  // one they are trying to move
  const here = startAt < 0 ? undefined : days[page];

  /** The server's own words, turned into one of the reasons this screen knows how to say. */
  const reasonOf = (detail?: string): string => {
    if (!detail) return 'other';
    if (detail.includes('working hours')) return 'hours';
    if (detail.includes('in the past')) return 'past';
    if (detail.includes('too far ahead')) return 'far';
    if (detail.includes('not planned') || detail.includes('closed')) return 'closed';
    return 'other';
  };

  const send = async () => {
    if (!asking || !row) return;
    setBusy(true); setRefused(null);
    try {
      const was = row.starts_at;
      const out = await call<{ done?: boolean; starts_at?: string }>('POST', `/appointments/${row.id}/change`, {
        kind: asking.kind,
        proposed_at: asking.kind === 'reschedule' && when ? proposedInstant(when) : null,
        seen_starts_at: was,
        note,
      });
      // `done` means the calendar moved rather than a question being asked
      if (out?.done && asking.kind === 'reschedule' && out.starts_at) onMoved(row.id, was, out.starts_at);
      setWhen(''); setNote('');
      onDone();
    } catch (e) {
      // Every refusal is said out loud. Only 409 used to be, and the two 409s said the same thing —
      // so a client who picked an hour somebody had just taken was told something untrue about their
      // therapist, and every 422 (an hour in the past, a Sunday, a year ahead) closed nothing and
      // said nothing at all.
      const err = e as { status?: number; detail?: string };
      if (err.status === 409) setRefused(err.detail === 'that hour is taken' ? 'taken' : 'moved');
      else setRefused(reasonOf(err.detail));
    }
    setBusy(false);
  };

  return (
    <Dialog open={!!asking} onOpenChange={(o) => !o && onClose()}
      title={asking?.kind === 'cancel'
        ? (immediate ? t('portal.cancelSession') : t('portal.askCancel'))
        : (immediate ? t('portal.move') : t('portal.askMove'))}
      description={row ? fmtDateTime(row.starts_at, lang) : ''}>
      <form className="grid gap-3" onSubmit={(e) => { e.preventDefault(); send(); }}>
        {asking?.kind === 'reschedule' && (
          <Field label={t('portal.whenInstead')}>
            {here && !own ? (
              <div className="grid gap-2">
                <div className="flex items-center gap-2">
                  <Button size="sm" variant="ghost" onClick={() => setDay((d) => d - 1)} disabled={page === 0}>←</Button>
                  <span className="flex-1 text-center text-[13px] font-semibold">{fmtDate(here[0], lang, 'EEEE, d MMM')}</span>
                  <Button size="sm" variant="ghost" onClick={() => setDay((d) => d + 1)} disabled={page >= days.length - 1}>→</Button>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {here[1].map((iso) => (
                    <button key={iso} type="button" onClick={() => setWhen(iso)} aria-pressed={when === iso}
                      className={clsx('pill h-9 px-3 text-[13px] font-semibold tabular-nums transition-colors',
                        when === iso ? 'bg-cta text-cta-ink' : 'bg-panel-2 text-text-2 hover:bg-panel-3')}>
                      {fmtDateTime(iso, lang).split(', ').pop()}
                    </button>
                  ))}
                </div>
                <button type="button" onClick={() => { setOwn(true); setWhen(''); }}
                  className="justify-self-start text-[13px] font-semibold text-primary hover:underline">
                  {t('portal.otherTime')}
                </button>
              </div>
            ) : (
              <div className="grid gap-2">
                <Input type="datetime-local" value={when.slice(0, 16)} onChange={(e) => setWhen(e.target.value)} required />
                {slots.length > 0 && (
                  <button type="button" onClick={() => setOwn(false)}
                    className="justify-self-start text-[13px] font-semibold text-primary hover:underline">
                    {t('portal.freeHours')}
                  </button>
                )}
              </div>
            )}
          </Field>
        )}
        <Field label={t('portal.aWord')}>
          <Textarea rows={2} value={note} onChange={(e) => setNote(e.target.value)} placeholder={t('portal.aWordHint')} />
        </Field>
        {refused && <div role="alert" className="text-[13px] font-semibold text-warning">{t(`portal.refused.${refused}`)}</div>}
        <Button type="submit" variant="primary" size="lg" loading={busy}
          disabled={asking?.kind === 'reschedule' && !when}>
          {immediate ? t('common.save') : t('portal.sendRequest')}
        </Button>
      </form>
    </Dialog>
  );
}
