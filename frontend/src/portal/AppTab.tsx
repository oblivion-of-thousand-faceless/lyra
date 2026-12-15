// A companion app as a place inside the portal.
//
// The host owns the chrome — all of it. The app's sections are drawn in the portal's own sidebar,
// where they open underneath the app's row; the frame below carries content and nothing else. Before
// this the host drew a title and a section dropdown *above* a frame that was itself drawing a title,
// a date and its own section names, so "Проекція" and "Сьогодні" each appeared twice on one screen
// (Taras, 2026-09-19: "проекцію і сьогодні дублюється").
//
// The bridge: `atlas:ready` / `atlas:route` / `atlas:height` come out, `atlas:navigate` /
// `atlas:theme` go in. The app is served through LYRA's own origin, so its cookie is not a
// third-party cookie and the space token never reaches the browser.
import { useEffect, useRef, useState } from 'react';
import { clsx } from 'clsx';
import { useT } from '../lib/i18n';
import { Button } from '../components/ui/Button';
import { IconOut } from '../components/icons/Icons';
import { Skeleton } from '../components/ui/Card';
import { readTheme, resolveMode, skinName, useTheme } from '../lib/theme';
import { base, type Portal } from './api';

type Section = { id: string; label: string };
type Msg =
  | { type: 'atlas:ready'; sections: Section[]; route: string }
  | { type: 'atlas:route'; route: string }
  | { type: 'atlas:height'; height: number };


export function AppTab({ app, lang, section, route, onSections, onRoute, onSection }: {
  app: Portal['apps'][number];
  lang: string;
  /** Which section the sidebar wants open. */
  section?: string;
  /** Which section the app says it is showing. */
  route?: string;
  onSections: (code: string, sections: Section[]) => void;
  onRoute: (code: string, route: string) => void;
  onSection: (id: string) => void;
}) {
  const { t } = useT();
  const frame = useRef<HTMLIFrameElement>(null);
  const [height, setHeight] = useState(720);
  const [ready, setReady] = useState(false);
  const [sections, setSections] = useState<Section[]>([]);
  const wanted = useRef<string | undefined>(section);

  const theme = useTheme();
  // the look travels in the address too, so the app's very first paint is already right
  const [src] = useState(() => {
    const t0 = readTheme();
    return `${base}/app/${app.code}/?embed=1&host=${encodeURIComponent(window.location.origin)}&lang=${lang}`
      + `&theme=${resolveMode(t0)}&skin=${skinName(t0)}`;
  });

  useEffect(() => {
    const onMessage = (e: MessageEvent) => {
      if (e.origin !== window.location.origin) return;              // only our own proxy speaks here
      if (e.source !== frame.current?.contentWindow) return;
      const m = e.data as Msg;
      if (!m || typeof m !== 'object') return;
      if (m.type === 'atlas:ready') {
        setSections(m.sections ?? []);
        onSections(app.code, m.sections ?? []);
        onRoute(app.code, m.route ?? '');
        setReady(true);
      }
      if (m.type === 'atlas:route') onRoute(app.code, m.route);
      if (m.type === 'atlas:height') setHeight(Math.max(480, Math.min(4000, m.height)));
    };
    window.addEventListener('message', onMessage);
    return () => window.removeEventListener('message', onMessage);
  }, [app.code, onSections, onRoute]);

  // An app that never says `atlas:ready` — a proxy error page, a bridge that did not load — used to
  // leave a blank 720-pixel card with nothing to read and nothing to press, and no way to tell
  // "loading" from "broken". After eight seconds the card says so and offers to try again.
  const [stuck, setStuck] = useState(false);
  const [attempt, setAttempt] = useState(0);
  /**
   * A new frame has never said `atlas:ready`, so it must not be treated as though it had.
   *
   * `attempt` is the iframe's key, so bumping it remounts the frame — but `ready` stayed true, and
   * every effect that tells the app something is keyed on it. Nothing was re-sent: not the sections,
   * not the theme, not the language, and not the viewport — so after any reconnect the dialog inside
   * the frame went back to centring itself against the whole frame, which is the bug that message
   * exists to prevent.
   */
  const reload = () => { setReady(false); setAttempt((n) => n + 1); };
  useEffect(() => {
    if (ready) { setStuck(false); return; }
    const id = window.setTimeout(() => setStuck(true), 8000);
    return () => window.clearTimeout(id);
  }, [ready, attempt]);

  /**
   * Offline, said plainly and at once.
   *
   * A connected app is the one part of this portal that cannot work without a network, and it cannot
   * be made to: its service worker refuses to register under an address that carries somebody's access
   * token, which is the right refusal. So the honest thing is to say so — not to sit blank for eight
   * seconds and then call itself stuck, which reads as "the app is broken" when the truth is "you are
   * on a train". And when the network comes back, it reloads itself rather than waiting to be asked.
   */
  const [offline, setOffline] = useState(() => typeof navigator !== 'undefined' && navigator.onLine === false);
  useEffect(() => {
    const down = () => setOffline(true);
    const up = () => {
      setOffline(false);
      if (!ready) { setStuck(false); reload(); }
    };
    window.addEventListener('offline', down);
    window.addEventListener('online', up);
    return () => { window.removeEventListener('offline', down); window.removeEventListener('online', up); };
  }, [ready]);

  // the sidebar asked for a section — before the frame is ready the wish is remembered, not lost
  useEffect(() => { wanted.current = section; }, [section]);
  useEffect(() => {
    if (!ready || !wanted.current) return;
    frame.current?.contentWindow?.postMessage({ type: 'atlas:navigate', route: wanted.current }, window.location.origin);
  }, [ready, section]);

  // the theme belongs to the portal; the app repaints with it
  useEffect(() => {
    frame.current?.contentWindow?.postMessage(
      { type: 'atlas:theme', theme: resolveMode(theme), skin: skinName(theme) }, window.location.origin);
  }, [theme, ready]);

  // and so does the language. It travelled in the address only, which is fixed at mount — and at that
  // moment the portal has often not yet applied the client's own language, so a Ukrainian client got
  // an English app and switching UK/EN afterwards changed nothing inside the frame.
  useEffect(() => {
    frame.current?.contentWindow?.postMessage({ type: 'atlas:lang', lang }, window.location.origin);
  }, [lang, ready]);

  /**
   * Which slice of the frame is on screen.
   *
   * A frame two thousand pixels tall has a two-thousand-pixel viewport, and `position: fixed` inside
   * it resolves against that — so the app's day dialog centred itself a thousand pixels below what
   * the person was looking at: the page dimmed and there was no dialog in it, and its toasts landed
   * off the bottom of the world. The host is the only side that knows where the window is.
   */
  useEffect(() => {
    if (!ready) return;
    let queued = 0;
    const send = () => {
      queued = 0;
      const box = frame.current?.getBoundingClientRect();
      if (!box) return;
      const top = Math.max(0, -box.top);
      const height = Math.max(0, Math.min(window.innerHeight, box.bottom) - Math.max(0, box.top));
      frame.current?.contentWindow?.postMessage({ type: 'atlas:viewport', top, height }, window.location.origin);
    };
    const onScroll = () => { if (!queued) queued = requestAnimationFrame(send); };
    send();
    window.addEventListener('scroll', onScroll, { passive: true, capture: true });
    window.addEventListener('resize', onScroll);
    return () => {
      if (queued) cancelAnimationFrame(queued);
      window.removeEventListener('scroll', onScroll, { capture: true });
      window.removeEventListener('resize', onScroll);
    };
  }, [ready, height]);

  // opened through LYRA's own origin, exactly like the frame: the app's space token stays on the
  // server, where it has always belonged
  const own = `${base}/app/${app.code}/?host=${encodeURIComponent(window.location.origin)}&lang=${lang}`
    + `&theme=${resolveMode(theme)}&skin=${skinName(theme)}`;

  return (
    <div className="grid gap-3">
      {/* the sidebar already says which app this is; the heading is for anyone not reading the sidebar */}
      <h1 className="sr-only">{app.name}</h1>
      {app.status === 'grace' && app.days_left != null && (
        <div className="surface-2 pad-row bg-warning-soft text-[14px] font-semibold text-warning">
          {t('portal.appGrace', { days: app.days_left })} · {t('portal.appKeep')}
        </div>
      )}

      {/* Below the sidebar's width there is no room to open a section list in the navigation — a rail
          of 76px has no labels, and a phone bar has five slots and no sixth. So under 1024px the app's
          sections are a switcher here, above its frame, and above that width the sidebar owns them.
          One of the two draws them; never both, which is how the same names ended up on screen twice. */}
      {/* a navigation, not a tab list: what it switches is a route inside somebody else's frame,
          there is no panel of ours underneath it, and `role="tab"` without that panel and without
          arrow keys promises a widget we do not have. `aria-current` is the honest word. */}
      {/* wrapped on a phone: the app's own sections ran 433px wide in a 374px viewport, so the last one
          was off-screen with nothing to say the row scrolled */}
      {sections.length > 1 && (
        <nav className="-mx-1 flex flex-wrap gap-1 px-1 wide:hidden" aria-label={app.name}>
          {sections.map((sec) => (
            <button key={sec.id} type="button" aria-current={route === sec.id ? 'page' : undefined} onClick={() => onSection(sec.id)}
              className={clsx('flex-none pill px-3.5 py-1.5 text-[13px] font-semibold transition-colors',
                route === sec.id ? 'bg-cta text-cta-ink' : 'bg-panel text-text-2')}>
              {sec.label}
            </button>
          ))}
        </nav>
      )}

      {offline && (
        <div className="surface-2 pad-row flex flex-wrap items-center gap-3 bg-panel-2 text-[14px] text-text-2">
          <span className="min-w-0 flex-1 font-semibold">{t('portal.appOffline')}</span>
        </div>
      )}

      {stuck && !offline && (
        <div className="surface-2 pad-row flex flex-wrap items-center gap-3 bg-warning-soft text-[14px] text-warning">
          <span className="min-w-0 flex-1 font-semibold">{t('portal.appStuck')}</span>
          <Button size="sm" onClick={() => {
            setStuck(false); reload();
            if (frame.current) frame.current.src = src;
          }}>{t('common.retry')}</Button>
        </div>
      )}

      {/* The app draws its own cards. Wrapping them in one of ours put a card inside a card on every
          screen of the only tab that is not ours — a border around a border, and the app's content
          inset from every other tab's by the width of two paddings. The frame is a plain block in the
          portal's own content column now, and the app has been told to stop re-centring itself. */}
      <div className="relative">
        {/* Until `atlas:ready` this was 720 pixels of nothing: no skeleton, no spinner, and the first
            thing that ever appeared was the "stuck" warning, eight seconds in. */}
        {!ready && (
          <div aria-hidden className="grid gap-3" style={{ minHeight: 320 }}>
            {/* the product's own skeleton, which stops moving under «тихо» and under
                prefers-reduced-motion; `animate-pulse` does neither */}
            <Skeleton className="h-28" />
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
              {[0, 1, 2].map((i) => <Skeleton key={i} className="h-20" />)}
            </div>
            <Skeleton className="h-44" />
          </div>
        )}
        <iframe key={attempt} ref={frame} src={src} title={app.name} loading="lazy"
          className={clsx('block w-full border-0 bg-transparent', !ready && 'absolute inset-0 opacity-0')}
          style={{ height }} />
      </div>

      <a href={own} target="_blank" rel="noreferrer"
        className="inline-flex items-center gap-1.5 justify-self-start px-1 text-[13px] font-medium text-text-3 transition-colors hover:text-text-2">
        <IconOut size={15} />{t('portal.appOwnWindow')}
      </a>
    </div>
  );
}
