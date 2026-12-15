// A conversation: bubbles, the time in small type, the input at the bottom — like the messengers billions use.
// Live updates over SSE; if the stream drops, we quietly poll for new messages.
// Shared by the practice and the portal: the only difference is who "I" am.
import { useEffect, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { clsx } from 'clsx';
import { IconCheck, IconSend } from '@/components/icons/Icons';
import { useT } from '@/lib/i18n';
import { onStreamsResumed, subscribeStream } from '@/lib/stream';
import { fmtDate, fmtTime } from '@/lib/format';
import type { Message } from '@/lib/types';

/**
 * Rows in id order, without duplicates, and the same array back when there is nothing new.
 *
 * The catch-up that runs when a tab comes back is concurrent with a live delivery, so a message that
 * arrived over the stream can be followed by an older one from the poll. Appending blindly rendered the
 * two in the wrong order — `ChatThread` groups and breaks days by comparing neighbours, so a spurious
 * divider appeared mid-conversation — and made the caller's "last id" go backwards, after which every
 * poll re-asked for a message it already had and filtered it out again until the next one arrived.
 */
export function mergeRows(prev: Message[], list: Message[]): Message[] {
  const seen = new Set(prev.map((m) => m.id));
  const fresh = list.filter((m) => !seen.has(m.id));
  if (!fresh.length) return prev;
  return [...prev, ...fresh].sort((a, b) => a.id - b.id);
}

/**
 * One live conversation. `key` is who the conversation is with: without it a switch from one client to
 * another leaves the previous thread on screen and the poll keeps asking about the previous person
 * (the effect's dependencies never change, so it never restarts).
 *
 * When that key is a client id, it is also the filter on what arrives over the stream. The practice's
 * stream is practice-wide on purpose — the inbox counts on it — so an open conversation was showing
 * every message any client sent, as an incoming bubble inside somebody else's thread, on a screen the
 * first person can be looking at. It also poisoned the id the catch-up poll asks `?after=` with. The
 * portal's stream carries one conversation and passes a name instead, so it filters nothing.
 */
export function useLiveMessages(key: string | number, load: (after?: number) => Promise<Message[]>, streamUrl: string, enabled = true) {
  const [rows, setRows] = useState<Message[]>([]);
  const lastId = useRef(0);
  // the poll must always call the current conversation's loader, not the one captured when it started
  const loadRef = useRef(load);
  loadRef.current = load;
  const merge = (list: Message[]) => setRows((r) => {
    const next = mergeRows(r, list);
    if (next === r) return r;
    lastId.current = Math.max(lastId.current, ...next.map((m) => m.id));
    return next;
  });
  useEffect(() => {
    if (!enabled) return;
    let alive = true;
    setRows([]); lastId.current = 0;
    loadRef.current().then((l) => alive && merge(l)).catch(() => {});
    const mine = (m: Message) => typeof key !== 'number' || m.client_id === key;
    const off = subscribeStream(streamUrl, (e) => {
      try { merge([JSON.parse(e.data) as Message].filter(mine)); } catch { /* ignore */ }
    });
    const catchUp = () => loadRef.current(lastId.current || undefined).then((l) => alive && l.length && merge(l)).catch(() => {});
    // the stream may have dropped: every half minute we ask whether anything was missed
    const poll = window.setInterval(catchUp, 30_000);
    // and the moment the tab is looked at again, without waiting out that half minute
    const resumed = onStreamsResumed(catchUp);
    return () => { alive = false; off(); resumed(); window.clearInterval(poll); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, streamUrl, enabled]);
  return { rows, merge };
}

export function ChatThread({ rows, me, onSend, header, empty, className, readOnly, docked, intro, starters, marks }:
  { rows: Message[]; me: 'therapist' | 'client'; onSend: (body: string) => Promise<unknown>;
    header?: React.ReactNode; empty: string; className?: string;
    /** A finished therapy: the thread stays, the composer goes. It used to stay and eat what was typed. */
    readOnly?: boolean;
    /** Whether this thread actually touches the bottom edge of the window; only then is there a home
        bar to clear. In the portal it sits in a card in the middle of the page, and the inset was
        34px of dead air under the input, on top of the page's own. */
    docked?: boolean;
    /** What an empty thread shows instead of a sentence in the middle of a void: who is on the other side. */
    intro?: React.ReactNode;
    /** Ways to begin, offered while nothing has been typed. They fill the box; they never send. */
    starters?: string[];
    /** Moments the conversation is read against — the sessions. Drawn between the messages they fall between. */
    marks?: { at: string; label: string }[] }) {
  const { t, lang } = useT();
  const [text, setText] = useState('');
  const [pending, setPending] = useState<{ key: number; body: string; failed?: boolean }[]>([]);
  const box = useRef<HTMLDivElement>(null);
  const bottom = useRef<HTMLDivElement>(null);
  const divider = useRef<HTMLDivElement>(null);
  // three lines of text in a 40px slit is a scroll inside a scroll: the box grows with what is in it,
  // up to the same ceiling every messenger uses
  const grow = useRef<HTMLTextAreaElement>(null);
  useEffect(() => {
    const el = grow.current;
    if (!el) return;
    el.style.height = 'auto';
    el.style.height = `${Math.min(128, el.scrollHeight)}px`;
  }, [text]);

  // Where the unread begin, decided once: the line has to stay where it was when the conversation
  // opened, or it walks down the screen as messages are marked read under the reader's eyes.
  const firstUnread = useRef<number | null>(null);
  if (firstUnread.current === null && rows.length) {
    firstUnread.current = rows.find((m) => m.sender !== me && !m.read_at)?.id ?? 0;
  }

  // the jump to "new messages" happens once, when the conversation opens. It used to happen on every
  // change, so each arriving message — and each message the person sent themselves — threw the view
  // back up to the divider, and they could not see what they had just written
  const jumped = useRef(false);
  useEffect(() => {
    const first = !jumped.current;
    jumped.current = true;
    if (divider.current && first) {
      divider.current.scrollIntoView({ block: 'center' });
      return;
    }
    const el = box.current;
    // follow the conversation only when the reader is already at the bottom: otherwise a new message
    // yanks the page away from what they were reading
    // the first paint counts as "already at the bottom": a box that has never been scrolled reports
    // scrollTop 0, so the test below decided the reader was far up the thread and left them there —
    // a person opening the conversation read a message from three days ago
    const near = first || !el || el.scrollHeight - el.scrollTop - el.clientHeight < 160;
    if (near) bottom.current?.scrollIntoView({ block: 'end' });
  }, [rows.length, pending.length]);

  const send = async (body: string) => {
    const key = Date.now() + Math.random();
    setPending((p) => [...p, { key, body }]);
    try {
      await onSend(body);
      setPending((p) => p.filter((x) => x.key !== key));
    } catch {
      setPending((p) => p.map((x) => (x.key === key ? { ...x, failed: true } : x)));
    }
  };
  const submit = () => {
    const body = text.trim();
    if (!body) return;
    setText('');
    send(body);
  };
  const onKey = (e: KeyboardEvent<HTMLTextAreaElement>) => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); submit(); } };

  // sorted and parsed once, not per message per keystroke
  const sessions = useMemo(() => (marks ?? []).map((k) => ({ ...k, ms: Date.parse(k.at) })).sort((a, b) => a.ms - b.ms), [marks]);
  // Ways to begin are for a conversation that has not begun, or has gone quiet. In the middle of one
  // they are a row of somebody else's sentences above every message a person writes.
  const latest = rows[rows.length - 1];
  const cold = !latest || Date.now() - Date.parse(latest.sent_at) > 3 * 86400_000;

  let lastDay = '';
  return (
    <div className={clsx('flex min-h-0 flex-col', className)}>
      {header}
      <div ref={box} className={clsx('min-h-0 flex-1 overflow-y-auto px-4 py-4', rows.length === 0 && pending.length === 0 && 'flex items-center justify-center')}>
        {rows.length === 0 && pending.length === 0 && (intro ?? <div className="max-w-[280px] text-center text-[14px] text-text-3">{empty}</div>)}
        <div className="flex flex-col">
          {rows.map((m, i) => {
            const day = fmtDate(m.sent_at, lang, 'd MMMM');
            const showDay = day !== lastDay; lastDay = day;
            const mine = m.sender === me;
            const prev = rows[i - 1];
            // one voice, one minute apart, same day — one block, so a conversation reads as speech
            const grouped = !showDay && prev && prev.sender === m.sender
              && +new Date(m.sent_at) - +new Date(prev.sent_at) < 5 * 60_000;
            const next = rows[i + 1];
            const last = !next || next.sender !== m.sender
              || +new Date(next.sent_at) - +new Date(m.sent_at) >= 5 * 60_000
              || fmtDate(next.sent_at, lang, 'd MMMM') !== day;
            // a session that happened between the previous message and this one
            // — compared as instants, not as strings: the two sides do not spell a timestamp the same way.
            // Before the very first message only the nearest one is drawn, not the whole history.
            const at = Date.parse(m.sent_at), from = prev ? Date.parse(prev.sent_at) : -Infinity;
            let between = sessions.filter((k) => k.ms <= at && k.ms > from);
            if (!prev) between = between.slice(-1);
            const startsUnread = firstUnread.current !== null && firstUnread.current > 0 && m.id === firstUnread.current;
            return (
              <div key={m.id} className={grouped ? 'mt-0.5' : 'mt-3 first:mt-0'}>
                {showDay && (
                  <div className="my-3 flex items-center gap-3">
                    <span className="h-px flex-1 bg-line" />
                    <span className="text-[12px] font-medium text-text-3">{day}</span>
                    <span className="h-px flex-1 bg-line" />
                  </div>
                )}
                {between.map((k) => (
                  <div key={k.at} className="my-4 flex justify-center">
                    <span className="pill border border-dashed border-line-strong px-3 py-1 text-[12px] font-semibold text-text-2">{k.label}</span>
                  </div>
                ))}
                {startsUnread && (
                  <div ref={divider} className="my-3 flex items-center gap-3">
                    <span className="h-px flex-1 bg-primary/40" />
                    <span className="text-[12px] font-semibold text-primary">{t('chat.newMessages')}</span>
                    <span className="h-px flex-1 bg-primary/40" />
                  </div>
                )}
                <div className={clsx('flex', mine ? 'justify-end' : 'justify-start')}>
                  <div data-msg={m.id} className={clsx('max-w-[min(78%,34rem)] px-3.5 py-2 text-[15px] leading-snug',
                    mine ? 'bg-cta text-cta-ink' : 'bg-panel-2 text-text',
                    mine
                      // a bubble is the skin's inner radius with its own corner pulled in on the side
                      // it is spoken from; every skin used to render the same 18px pill
                      ? clsx('rounded-inner', grouped && 'rounded-tr-mark', 'rounded-br-mark')
                      : clsx('rounded-inner', grouped && 'rounded-tl-mark', 'rounded-bl-mark'))}>
                    <div className="whitespace-pre-wrap break-words">{m.body}</div>
                    {last && (
                      <div className={clsx('mt-0.5 flex items-center justify-end gap-1 text-right text-[11px]', mine ? 'text-cta-ink/60' : 'text-text-3')}>
                        {fmtTime(m.sent_at, lang)}
                        {mine && <span role="img" aria-label={t('chat.delivered')}><IconCheck size={12} /></span>}
                      </div>
                    )}
                  </div>
                </div>
              </div>
            );
          })}
          {/* the message is on screen before the network has heard of it, and says so if it never arrives */}
          {pending.map((p) => (
            <div key={p.key} className="mt-0.5 flex justify-end">
              <div className={clsx('max-w-[min(78%,34rem)] rounded-inner rounded-br-mark bg-cta px-3.5 py-2 text-[15px] leading-snug text-cta-ink', p.failed ? 'opacity-100' : 'opacity-60')}>
                <div className="whitespace-pre-wrap break-words">{p.body}</div>
                <div className="mt-0.5 text-right text-[11px] text-cta-ink/70">
                  {p.failed
                    ? <button onClick={() => { setPending((list) => list.filter((x) => x.key !== p.key)); send(p.body); }} className="font-semibold underline">{t('chat.retry')}</button>
                    : t('chat.sending')}
                </div>
              </div>
            </div>
          ))}
        </div>
        <div ref={bottom} />
      </div>
      {/* `data-chat-composer` is what the unlayered rule in index.css keeps clear of the create button:
          between the phone bar and a window wide enough to have a gutter, that button stands in the
          page's bottom-right corner, and so does Send — at 1024 the thing under «Надіслати» was the
          button that opens the create menu */}
      {!readOnly && !!starters?.length && !text && cold && (
        <div className="scroll-x flex flex-none gap-1.5 px-3 pb-1 pt-2">
          {starters.map((line) => (
            <button key={line} type="button" onClick={() => { setText(line); grow.current?.focus(); }}
              className="pill flex-none border border-line-strong px-3 py-1.5 text-[13px] font-medium text-text-2 transition-colors hover:bg-panel-2 hover:text-text">
              {line}
            </button>
          ))}
        </div>
      )}
      {!readOnly && (
        <div data-chat-composer className="flex flex-none items-end gap-2 border-t border-line bg-panel px-3 py-2.5"
          style={{ paddingBottom: docked ? 'calc(10px + env(safe-area-inset-bottom))' : 10 }}>
          <textarea value={text} onChange={(e) => setText(e.target.value)} onKeyDown={onKey} rows={1}
            placeholder={t('chat.placeholder')} aria-label={t('chat.placeholder')} ref={grow}
            className="max-h-32 min-h-[40px] flex-1 resize-none rounded-field bg-panel-2 px-4 py-2.5 text-[15px] leading-snug outline-none placeholder:text-text-3 focus:ring-4 focus:ring-primary-soft" />
          <button type="button" onClick={submit} disabled={!text.trim()} aria-label={t('chat.send')}
            className="flex h-10 w-10 flex-none items-center justify-center pill bg-cta text-cta-ink transition-colors disabled:opacity-40 hover:bg-cta-hover"><IconSend size={17} /></button>
        </div>
      )}
    </div>
  );
}
