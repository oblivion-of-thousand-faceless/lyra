// The client's magic-link portal: the app between sessions.
//
// Five places at most, because that is what a phone's bottom bar holds: the day, the conversation,
// the journal, the sessions, and one per connected method. Crisis help is not one of them — it lives
// in a corner of the shell, always the same corner. Goals, habits, the marathon and the metrics are
// not here at all: they belong to the method app, and LYRA connects it instead of copying it.
import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { clsx } from 'clsx';
import type { Message } from '../lib/types';
import { ChatThread, useLiveMessages } from '../components/domain/Chat';
import { MethodScreen } from './MethodScreen';
import { LANG_KEY, useT } from '../lib/i18n';
import type { Instrument, Lang } from '../lib/types';
import { fmtDate, todayISO } from '../lib/format';
import { dayInZone, setZone } from '../lib/tz';
import { Card, EmptyState } from '../components/ui/Card';
import { Avatar } from '../components/ui/Avatar';
import { IconApp, IconArchive, IconChat, IconHeart, IconJournal, IconSessions, IconToday, IconTasks } from '../components/icons/Icons';
import { PortalContext, base, call, type Portal } from './api';
import { TodayTab } from './TodayTab';
import { RecordTab } from './RecordTab';
import { TasksTab } from './TasksTab';
import { SessionsTab } from './SessionsTab';
import { SupportTab } from './SupportTab';
import { ArchiveTab } from './ArchiveTab';
import { ClosedNote } from './ClosedNote';
import { ReportDialog } from './ReportDialog';
import { PeopleDialog, readCards, usePeople } from './People';
import { PortalShell, type NavItem } from './PortalShell';
import { AppTab } from './AppTab';
import { Ambient } from './ambient/Ambient';
import { activeDays, seedOf } from './ambient/days';

type Section = { id: string; label: string };

export function PortalApp() {
  const { t, lang, setLang } = useT();
  const [data, setData] = useState<Portal | null>(null);
  const [invalid, setInvalid] = useState(false);
  const [instruments, setInstruments] = useState<Instrument[]>([]);
  // the address carries a place and, where a place has more than one view, which view: «Динаміка» was
  // reachable only by tapping, so a person who looked at it, opened the conversation and came back
  // landed on the entries again, and could not keep a link to their own charts
  const [where, setWhere] = useState<string>(() => location.hash.replace('#', '') || 'today');
  const [method, setMethod] = useState(0);
  const [reporting, setReporting] = useState(false);
  const [switching, setSwitching] = useState(false);
  // what a connected app told us about itself, kept so the sidebar can draw its sections on any screen
  const [sections, setSections] = useState<Record<string, Section[]>>(() => {
    try { return JSON.parse(localStorage.getItem('portal.sections') || '{}'); } catch { return {}; }
  });
  const [route, setRoute] = useState<Record<string, string>>({});
  const [wanted, setWanted] = useState<Record<string, string>>({});
  const goTo = (k: string) => { setWhere(k); location.hash = k; window.scrollTo({ top: 0 }); };
  // the address carries the place, so the browser's own Back has to lead back: without this the hash
  // changed and the screen did not, which also made every deep link into the portal land on "today"
  useEffect(() => {
    const onHash = () => setWhere(location.hash.replace('#', '') || 'today');
    window.addEventListener('hashchange', onHash);
    return () => window.removeEventListener('hashchange', onHash);
  }, []);

  const onSections = useCallback((code: string, list: Section[]) => {
    setSections((prev) => {
      if (JSON.stringify(prev[code]) === JSON.stringify(list)) return prev;
      const next = { ...prev, [code]: list };
      try { localStorage.setItem('portal.sections', JSON.stringify(next)); } catch { /* private mode */ }
      return next;
    });
  }, []);
  const onRoute = useCallback((code: string, id: string) => setRoute((p) => (p[code] === id ? p : { ...p, [code]: id })), []);

  // A link that does not work and a network that does not answer are different things to be told.
  // Any failure at all used to replace the whole portal with «Посилання не діє», so one flaky moment
  // of Wi-Fi, one 500 or one 429 told a person their access had been taken away.
  const [offline, setOffline] = useState(false);
  const reload = useCallback(async () => {
    try {
      setData(await call<Portal>('GET', ''));
      setInvalid(false); setOffline(false);
    } catch (e) {
      const status = (e as { status?: number }).status ?? 0;
      if (status === 404 || status === 410) setInvalid(true);
      else setOffline(true);
    }
  }, []);
  // the questionnaires a therapist can send. One failed request used to leave this empty for good,
  // and «Заповнити зараз» then did nothing for ever, with the row still counted as outstanding —
  // so it is retried, and the screen is told when it has given up
  const [noInstruments, setNoInstruments] = useState(false);
  const loadInstruments = useCallback(async (tries = 2): Promise<void> => {
    try {
      // `res.ok` first: a 404 or 500 answers `{"detail": …}`, which parses perfectly well, and the screen
      // then called `.find` on an object — an exception during render, and the portal is a white page
      // because there is no error boundary above it
      const res = await fetch('/api/instruments');
      if (!res.ok) throw new Error(String(res.status));
      const list = await res.json();
      if (!Array.isArray(list)) throw new Error('not a list');
      setInstruments(list);
      setNoInstruments(false);
    } catch {
      if (tries > 0) { await new Promise((r) => setTimeout(r, 1500)); return loadInstruments(tries - 1); }
      setNoInstruments(true);
    }
  }, []);
  useEffect(() => { reload(); loadInstruments(); }, [reload, loadInstruments]);
  // the practice's own zone, before anything is placed by the clock: every hour on these screens was
  // planned in it, and the browser's is only a guess until this arrives
  useEffect(() => { if (data?.zone) setZone(data.zone); }, [data?.zone]);

  // the therapist's language is a starting point, not an override: the guard used to read a key that
  // does not exist (`lang` rather than `lyra.lang`), so a client who chose English got Ukrainian back
  // on every reload
  useEffect(() => {
    if (data && data.lang !== lang && !localStorage.getItem(LANG_KEY)) setLang(data.lang);
  }, [data]); // eslint-disable-line react-hooks/exhaustive-deps

  // The conversation is live for as long as the portal is open — not only while the chat is on screen.
  // Only while the conversation is on screen. Reading a thread marks the therapist's messages read, so
  // mounting this on every screen meant opening the portal at all cleared the unread badge and the
  // «Нові повідомлення» divider before the person had seen a word of it.
  const talking = ['chat', 'archive'].includes(where.split('/')[0]);
  const live = useLiveMessages('portal', (after) => call<Message[]>('GET', `/messages${after ? `?after=${after}` : ''}`),
    `${base}/messages/stream`, talking);
  const seenId = useRef(0);
  useEffect(() => {
    const last = live.rows.at(-1)?.id ?? 0;
    if (seenId.current && last > seenId.current) reload();   // a new message also changes the unread count
    seenId.current = last;
  }, [live.rows, reload]);
  // a phone may sleep through the stream: whatever happened while the tab was hidden arrives on return
  useEffect(() => {
    const wake = () => { if (document.visibilityState === 'visible') reload(); };
    document.addEventListener('visibilitychange', wake);
    return () => document.removeEventListener('visibilitychange', wake);
  }, [reload]);

  // The day takes the colour of how it went. Not decoration: the one number a person gives this place
  // every day is the only thing here that is theirs alone, and the room answering to it is the quietest
  // way to say it was heard. It is the ambient layer the canvas already had, tinted — nothing new is
  // drawn, nothing moves, and it goes away with the quiet switch like every other atmosphere.
  useEffect(() => {
    const root = document.documentElement;
    const todays = [...(data?.checkins ?? [])].reverse()
      .find((c) => dayInZone(new Date(c.at)) === todayISO());
    if (!todays) { root.style.removeProperty('--mood-tint'); return; }
    // from the hard end to the good one, at the weight of the glow it joins
    const tint = ['', 'rgba(224, 92, 92, .14)', 'rgba(224, 146, 60, .13)', 'rgba(150, 150, 170, .10)',
      'rgba(90, 170, 200, .13)', 'rgba(80, 195, 150, .15)'][todays.mood] ?? '';
    root.style.setProperty('--mood-tint', tint);
  }, [data?.checkins]);

  // this browser remembers every portal it has been opened with, which is exactly the set of cards
  // this device is entitled to: the server never hands one card's link to another
  const { people, reload: reloadPeople } = usePeople(data?.client_id, data?.therapist_name);

  // A dead end is still a screen somebody reads: links expire after ninety days by design, so an
  // ordinary client will see this one. It says what to do next instead of three words and a language
  // switch — and deliberately does not say whether the link was revoked or simply ran out.
  if (invalid) {
    return (
      <Plain lang={lang} setLang={setLang}>
        <Card>
          <EmptyState title={t('portal.invalid')} hint={t('portal.invalidHint')} />
        </Card>
      </Plain>
    );
  }
  if (offline && !data) {
    return (
      <Plain lang={lang} setLang={setLang}>
        <Card>
          <EmptyState title={t('portal.offline')} hint={t('portal.offlineHint')}
            action={<button type="button" onClick={() => void reload()}
              className="pill bg-cta px-4 py-2 text-[14px] font-semibold text-cta-ink">{t('common.retry')}</button>} />
        </Card>
      </Plain>
    );
  }
  if (!data) return <Plain lang={lang} setLang={setLang}><div className="py-10 text-center text-text-3">{t('common.loading')}</div></Plain>;

  const apps: NavItem[] = data.apps.map((a) => ({
    key: `app:${a.code}`, label: a.tab || a.name, icon: IconApp, sections: sections[a.code],
  }));
  // crisis help is not one of the places: it lives in the corner of the shell
  const crisis: NavItem = { key: 'support', label: t('portal.tab.support'), icon: IconHeart };
  // After the work is closed the portal stops being about the therapy: what the person kept comes
  // first, and everything from the therapy waits in one quiet archive.
  const items: NavItem[] = data.closed
    ? [...apps, { key: 'archive', label: t('portal.tab.archive'), icon: IconArchive }]
    : [
      { key: 'today', label: t('portal.tab.today'), icon: IconToday },
      { key: 'chat', label: t('portal.tab.chat'), icon: IconChat, badge: data.messages_unread },
      { key: 'record', label: t('portal.tab.record'), icon: IconJournal },
      { key: 'sessions', label: t('portal.tab.sessions'), icon: IconSessions },
      // after the four the phone's bar holds: on a phone this is the first of the places behind «Ще»
      { key: 'tasks', label: t('portal.tab.tasks'), icon: IconTasks },
      ...apps,
    ];
  const home = items[0]?.key ?? 'today';
  const [tab, part] = [where.split('/')[0], where.split('/')[1]];
  const current = items.some((i) => i.key === tab) || tab === crisis.key ? tab : home;
  const app = current.startsWith('app:') ? data.apps.find((a) => `app:${a.code}` === current) : undefined;

  return (
    <PortalContext.Provider value={{ data, reload, instruments, noInstruments, today: todayISO(), openSafety: () => goTo('support'), openMethod: setMethod }}>
      {/* the living ground: one light for every day in the last thirty the person showed up for */}
      <Ambient lights={activeDays(data, todayISO())} seed={seedOf(data.client_name)} />
      <PortalShell items={items} tab={current} onTab={goTo} lang={lang} setLang={setLang}
        me={data.client_name} crisis={crisis} exportUrl={`${base}/export`} wide={!!app} roomy={tab === 'today' || tab === 'sessions' || tab === 'tasks' || (tab === 'record' && part !== 'progress')}
        section={app ? route[app.code] : undefined}
        onSection={(key, id) => { setWanted((p) => ({ ...p, [key.slice(4)]: id })); goTo(key); }}
        onReport={() => setReporting(true)}
        onPeople={() => setSwitching(true)}
        people={people && people.others.length
          ? [{ therapist: people.me.therapist, unread: data.messages_unread },
            ...people.others.map((o) => ({ therapist: o.therapist, unread: o.unread }))]
          : undefined}>
        {data.closed && <ClosedNote at={data.closed.at} onArchive={() => goTo('archive')} />}
        {current === 'today' && <TodayTab goTo={goTo} />}
        {current === 'archive' && <ArchiveTab rows={live.rows} />}
        {current === 'chat' && (
          <ChatScreen therapist={data.therapist_name} hours={data.reply_hours} rows={live.rows} merge={live.merge}
            onRead={reload} others={people?.others ?? []}
            sessions={data.schedule.past.filter((s) => s.status === 'held').map((s) => s.starts_at)} />
        )}
        {current === 'tasks' && <TasksTab />}
        {current === 'record' && <RecordTab part={part} onPart={(p) => goTo(p === 'entries' ? 'record' : `record/${p}`)} />}
        {current === 'sessions' && <SessionsTab onWrite={() => goTo('chat')} />}
        {current === 'support' && <SupportTab plan={data.safety_plan} onWrite={() => goTo('chat')} />}
        {app && (
          <AppTab app={app} lang={lang} section={wanted[app.code]} route={route[app.code]}
            onSections={onSections} onRoute={onRoute}
            onSection={(id) => setWanted((p) => ({ ...p, [app.code]: id }))} />
        )}

        <MethodScreen run={data.methods.find((m) => m.run_id === method) ?? null} open={!!method} onClose={() => setMethod(0)} />
        <ReportDialog open={reporting} onClose={() => setReporting(false)} />
        <PeopleDialog open={switching} onClose={() => setSwitching(false)} people={people} reload={reloadPeople} />
      </PortalShell>
    </PortalContext.Provider>
  );
}

/** Before the portal has anything to show — the same canvas, without navigation. */
function Plain({ children, lang, setLang }: { children: React.ReactNode; lang: Lang; setLang: (l: Lang) => void }) {
  return (
    <div className="min-h-dvh">
      <div className="mx-auto grid w-full max-w-xl gap-4 px-3 py-6">
        <div className="flex items-center justify-end gap-1.5">
          <div className="flex h-9 items-center pill border border-line-strong p-1 text-xs font-semibold">
            {(['uk', 'en'] as const).map((l) => (
              <button key={l} onClick={() => setLang(l)} className={clsx('h-7 pill px-2.5', lang === l ? 'bg-cta text-cta-ink' : 'text-text-3')}>{l.toUpperCase()}</button>
            ))}
          </div>
        </div>
        {children}
      </div>
    </div>
  );
}

/**
 * The conversation: a place, not a pop-up. The reply-time line is the therapist's own promise.
 *
 * With more than one therapist it opens with a row of them. Each conversation stays inside its own
 * card — which is the whole point, since two practices are two practices — so choosing another one
 * moves this browser to that card with its own link. Nothing is ever read across the boundary; the
 * only thing shared is that this device holds both links.
 */
function ChatScreen({ therapist, hours, rows, merge, onRead, others, sessions }:
  { therapist: string; hours: string;
    /** When the two met: the conversation is read against those days. */
    sessions: string[]; rows: Message[]; merge: (list: Message[]) => void; onRead: () => void;
    others: { client_id: number; therapist: string; unread: number; live: boolean }[] }) {
  const { t, lang } = useT();
  const cards = readCards();
  /** Whether this row's therapist name is on the screen more than once, here or as the current card. */
  const twin = (o: { client_id: number; therapist: string }) =>
    o.therapist === therapist || others.some((x) => x.client_id !== o.client_id && x.therapist === o.therapist);
  // opening the conversation marks it read, and the badge in the navigation follows
  useEffect(() => { onRead(); }, []);   // eslint-disable-line react-hooks/exhaustive-deps

  // the conversation fills whatever is left of the window under it, whatever sits above it
  const box = useRef<HTMLElement>(null);
  const [tall, setTall] = useState(0);
  useLayoutEffect(() => {
    const fit = () => {
      const el = box.current;
      if (!el) return;
      const top = el.getBoundingClientRect().top;
      const below = window.innerWidth < 640 ? 88 : 28;    // the phone's bar, or the page's own air
      setTall(Math.max(420, window.innerHeight - top - below));
    };
    fit();
    window.addEventListener('resize', fit);
    return () => window.removeEventListener('resize', fit);
  }, [others.length]);
  return (
    <div className="stack">
    <h1 className="sr-only">{t('portal.tab.chat')}</h1>
    {/* Wrapped, not scrolled: two or three cards fit on a phone by going onto a second line, while a
        scroller cut the last pill at the edge of the screen and looked broken rather than scrollable.
        Not tabs either: each of these is a whole other portal at its own address, and a tab promises a panel
        below it plus arrow keys we do not implement. They are links to the conversation of another
        card, and the one we are in says so with `aria-current`. A card whose link this device does not
        hold says why in words — a `title` on a disabled control is announced to nobody, and shown to
        no one at all on a phone. */}
    {others.length > 0 && (
      <nav className="flex flex-wrap gap-1.5" aria-label={t('people.title')}>
        <span aria-current="page" className="pill flex flex-none items-center gap-2 bg-cta px-3 py-1.5 text-[13px] font-semibold text-cta-ink">
          <Avatar name={therapist} size="sm" />{therapist}
        </span>
        {others.map((o) => {
          const card = cards.find((c) => c.clientId === o.client_id);
          if (!card) {
            return (
              // a sentence does not go in a pill: at 999px of radius a wrapped line becomes an
              // ellipse the height of a paragraph, and this one sat above the conversation
              <span key={o.client_id}
                className="surface-2 flex w-full items-center gap-2 bg-panel px-3 py-1.5 text-[13px] text-text-3 sm:w-auto">
                <Avatar name={o.therapist} size="sm" />
                <span className="min-w-0 flex-1">
                  <span className="block truncate">
                    {o.therapist}{twin(o) ? ` · ${t('people.card', { id: o.client_id })}` : ''}
                  </span>
                  <span className="block truncate text-[11px]">{t('people.openItsLink')}</span>
                </span>
              </span>
            );
          }
          return (
            <button key={o.client_id} type="button"
              onClick={() => { location.href = `/c/${encodeURIComponent(card.token)}#chat`; }}
              className="pill flex flex-none items-center gap-2 bg-panel px-3 py-1.5 text-[13px] font-semibold text-text-2 transition-colors hover:bg-panel-2">
              <Avatar name={o.therapist} size="sm" />{o.therapist}
              {/* two therapists can share a name, and two cards with one therapist certainly do */}
              {twin(o) && <span className="font-normal text-text-3">{t('people.card', { id: o.client_id })}</span>}
              {o.unread > 0 && <span className="pill bg-primary px-1.5 text-[11px] font-bold leading-5 text-on-primary">{o.unread}</span>}
            </button>
          );
        })}
      </nav>
    )}
    {/* measured, not guessed: the card used to subtract a fixed 160px from the viewport, and with the
        row of therapists above it the composer ended up underneath the navigation bar */}
    <Card ref={box} style={{ height: tall || undefined }}
      className="flex min-h-[420px] flex-col overflow-hidden p-0">
      <ChatThread rows={rows} me="client" empty={t('portal.messagesEmpty')} className="h-full"
        starters={[0, 1, 2, 3].map((i) => t(`chat.starters.${i}`))}
        marks={sessions.map((at) => ({ at, label: `${t('chat.sessionMark')} · ${fmtDate(at, lang, 'd MMMM')}` }))}
        intro={
          <div className="grid max-w-[340px] justify-items-center gap-3 text-center">
            <Avatar name={therapist} size="lg" />
            {/* the hours are in the header directly above; said twice they are an explanation */}
            <div className="font-display text-[22px] font-extrabold leading-tight">{therapist}</div>
          </div>
        }
        onSend={async (b) => { const m = await call<Message>('POST', '/messages', { body: b }); merge([m]); }}
        header={
          <div className="pad-row flex flex-none items-center gap-3 border-b border-line">
            <Avatar name={therapist} size="md" />
            <div className="min-w-0 flex-1">
              <div className="truncate font-display text-[17px] font-bold leading-tight">{therapist}</div>
              <div className="text-[12px] text-text-3">{t('chat.replyHours', { hours })}</div>
            </div>
          </div>
        } />
    </Card>
    </div>
  );
}
