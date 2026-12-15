// The shell: a top bar on desktop (logo · sections in the centre · search, "Create", the person),
// a bottom tab bar and a floating "+" on a phone. The left panel is gone: it made the
// product look like a work tool for teams rather than a thing for a person (research 3).
// Keyboard: n — write down a thought, ⌘K — search.
import { useEffect, useState, type ReactNode } from 'react';
import { NavLink, useNavigate } from 'react-router-dom';
import { CalendarDays, Home, Languages, LogOut, MessageCircle, Search, Settings, Sparkles, Users, WifiOff } from 'lucide-react';
import { clsx } from 'clsx';
import { useT } from '@/lib/i18n';
import { useAuth } from '@/lib/auth';
import { api } from '@/lib/api';
import { keys, queryClient } from '@/lib/queries';
import { offline } from '@/lib/offline';
import { setZone, useZone } from '@/lib/tz';
import { onStreamsResumed, subscribeStream } from '@/lib/stream';
import { useQuery } from '@tanstack/react-query';
import { CommandPalette } from './CommandPalette';
import { QuickCaptureDialog } from './QuickCaptureDialog';
import { CreateFab } from './CreateFab';
import { MessagesDock } from './MessagesDock';
import { Logo } from './Logo';
import { Dropdown } from '@/components/ui/Misc';
import { Avatar } from '@/components/ui/Avatar';

/**
 * The bar holds places, not features: the day, people, time and the methods library.
 * Messages are a stream, so they live in the dock at the bottom left; settings are in the avatar menu.
 * A new feature first looks for a home inside these places (research 6, 2026-09-17).
 */
const NAV = [
  { to: '/', key: 'nav.today', icon: Home, end: true },
  { to: '/clients', key: 'nav.clients', icon: Users },
  { to: '/calendar', key: 'nav.calendar', icon: CalendarDays },
  { to: '/methods', key: 'nav.methods', icon: Sparkles },
];
// there is no dock on a phone, so conversations become the fifth icon — and that is the ceiling
const MOBILE_NAV = [...NAV.slice(0, 3), { to: '/messages', key: 'nav.messages', icon: MessageCircle, end: false }, NAV[3]];

export function AppShell({ children }: { children: ReactNode }) {
  const { t, lang, setLang } = useT();
  const { me, setMe } = useAuth();
  const nav = useNavigate();
  const [search, setSearch] = useState(false);
  const [capture, setCapture] = useState(false);
  const [online, setOnline] = useState(navigator.onLine);
  // The therapist's zone is needed across the whole practice, so it is read once after sign-in and
  // every screen under this shell subscribes to it — until it arrives, times are the browser's.
  //
  // Both halves of that matter, and both were missing. Only the calendar subscribed, so the rest of
  // the cabinet was drawn in the browser's zone and never redrawn when the real one landed: the home
  // screen said 18:00 and the calendar 19:00 for the same meeting. And the effect below ran once with
  // `undefined` before the settings query resolved, which cleared the zone remembered from the last
  // visit — the very memory that exists so a schedule is not drawn an hour off and then jumped.
  useZone();
  const { data: settings } = useQuery({ queryKey: keys.settings, queryFn: api.settings, enabled: !!me });
  const { data: today } = useQuery({ queryKey: keys.today, queryFn: api.today, enabled: !!me, refetchInterval: 60_000 });
  const unread = today?.unread_messages ?? 0;
  useEffect(() => { if (settings?.timezone) setZone(settings.timezone); }, [settings?.timezone]);

  // One stream for the whole practice: a client's message lights up the badge and the inbox at once,
  // instead of waiting out a minute of polling. The threads keep their own streams for the messages themselves.
  useEffect(() => {
    if (!me) return;
    const touch = () => {
      queryClient.invalidateQueries({ queryKey: keys.inbox });
      queryClient.invalidateQueries({ queryKey: keys.today });
    };
    // the same address an open conversation listens to: they share one socket, not two
    const off = subscribeStream('/api/messages/stream', touch);
    const resumed = onStreamsResumed(touch);
    return () => { off(); resumed(); };
  }, [me]);

  // a capture that reaches the server has to appear as a note, not disappear: the shell is always
  // mounted, so this is the one place that can redraw whichever screen is open when the queue empties
  useEffect(() => offline.onFlush(() => {
    queryClient.invalidateQueries({ queryKey: keys.today });
    queryClient.invalidateQueries({ queryKey: ['notes'] });
  }), []);

  useEffect(() => {
    const on = () => setOnline(true), off = () => setOnline(false);
    window.addEventListener('online', on); window.addEventListener('offline', off);
    return () => { window.removeEventListener('online', on); window.removeEventListener('offline', off); };
  }, []);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement;
      const typing = ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName) || target.isContentEditable;
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); setSearch(true); }
      else if (!typing && !e.metaKey && !e.ctrlKey && e.key === 'n') { e.preventDefault(); setCapture(true); }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  const logout = async () => {
    try { await api.logout(); } catch { /* the session is dead anyway */ }
    queryClient.clear();
    setMe(null);
    setZone(null);   // whoever signs in next must not inherit someone else's zone
    nav('/login');
  };

  const personMenu = (
    <Dropdown trigger={<button className="rounded-full outline-none focus-visible:ring-2 focus-visible:ring-primary" aria-label={me?.name || me?.email}><Avatar name={me?.name || me?.email || '·'} size="md" /></button>}
      items={[
        { label: t('nav.settings'), icon: <Settings size={14} />, onSelect: () => nav('/settings') },
        { label: lang === 'uk' ? 'English' : 'Українська', icon: <Languages size={14} />, onSelect: () => setLang(lang === 'uk' ? 'en' : 'uk') },
        { label: t('auth.logout'), icon: <LogOut size={14} />, onSelect: logout, danger: true },
      ]} />
  );

  return (
    <div className="min-h-dvh">
      {/* top bar — desktop */}
      <header data-app-header data-wave-host className="relative sticky top-0 z-30 hidden overflow-hidden border-b border-line bg-panel md:block">
        <div className="mx-auto flex h-16 max-w-[1180px] items-center gap-4 px-6">
          <NavLink to="/" className="flex items-center gap-2.5">
            <Logo size={34} className="text-brand" />
            <span className="hidden font-display text-[18px] font-extrabold tracking-[.1em] text-brand lg:block">LYRA</span>
          </NavLink>
          <nav className="absolute left-1/2 flex -translate-x-1/2 items-center gap-0.5 rounded-full bg-panel-2 p-1">
            {NAV.map((n) => (
              <NavLink key={n.to} to={n.to} end={n.end}
                className={({ isActive }) => clsx('flex items-center gap-2 rounded-full px-4 py-1.5 text-sm font-semibold transition-colors',
                  isActive ? 'bg-cta text-cta-ink shadow-[var(--shadow-cta)]' : 'text-text-2 hover:text-text')}>
                <n.icon size={16} />{t(n.key)}
              </NavLink>
            ))}
          </nav>
          <div className="ml-auto flex items-center gap-2">
            {!online && <span className="flex items-center gap-1 text-xs text-warning"><WifiOff size={14} />{t('common.offline')}</span>}
            <button onClick={() => setSearch(true)} title={t('common.search')} className="flex h-10 items-center gap-2 rounded-full bg-panel-2 px-3 text-sm text-text-3 transition hover:bg-panel-3 lg:pr-4">
              <Search size={16} /><span className="hidden lg:inline">{t('common.search')}</span>
            </button>
            {personMenu}
          </div>
        </div>
      </header>

      {/* top bar — phone */}
      <header data-app-header data-wave-host className="relative sticky top-0 z-30 flex items-center gap-2 overflow-hidden border-b border-line bg-panel px-3 py-2 md:hidden" style={{ paddingTop: 'calc(8px + env(safe-area-inset-top))' }}>
        <NavLink to="/" className="flex items-center gap-2 text-brand"><Logo size={28} /><span className="font-display font-extrabold tracking-[.1em]">LYRA</span></NavLink>
        <div className="flex-1" />
        {!online && <WifiOff size={16} className="text-warning" />}
        <button onClick={() => setSearch(true)} className="rounded-full p-2 text-text-2 hover:bg-panel-3" aria-label={t('common.search')}><Search size={20} /></button>
        {personMenu}
      </header>

      {/* the floats live in the bottom corners: outside the column when the window is wide enough for
          that, and over the page's own air below it — so the page keeps a dock's worth of air at the
          bottom rather than ending underneath one */}
      <main data-app-main className="mx-auto w-full max-w-[1180px] px-3 py-4 pb-36 md:px-6 md:py-8 md:pb-24">{children}</main>

      <CreateFab onCapture={() => setCapture(true)} />
      <MessagesDock />

      {/* bottom navigation — phone */}
      <nav data-app-nav className="fixed inset-x-0 bottom-0 z-30 grid grid-cols-5 border-t border-line bg-panel md:hidden" style={{ paddingBottom: 'env(safe-area-inset-bottom)' }}>
        {MOBILE_NAV.map((n) => (
          <NavLink key={n.to} to={n.to} end={n.end}
            className={({ isActive }) => clsx('relative flex flex-col items-center gap-0.5 py-2 text-[10px] font-semibold', isActive ? 'text-primary' : 'text-text-3')}>
            <n.icon size={20} />{t(n.key)}
            {n.to === '/messages' && unread > 0 && <span className="absolute right-[18%] top-1 rounded-full bg-primary px-1.5 text-[10px] leading-4 text-on-primary">{unread}</span>}
          </NavLink>
        ))}
      </nav>

      <CommandPalette open={search} onOpenChange={setSearch} />
      <QuickCaptureDialog open={capture} onOpenChange={setCapture} />
    </div>
  );
}
