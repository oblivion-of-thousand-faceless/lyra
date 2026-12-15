// The shell of the client's portal.
//
// One navigation in three shapes: a sidebar from 1024px, a rail from 640px, a bar at the bottom only
// below that. Nothing is anchored to the bottom of a desktop window — that is where the macOS Dock
// lives, and every product we looked at navigates from the side there.
//
// Whose name is at the top changed on 2026-09-19. It used to be the therapist's, in bold, with the
// words "ваш терапевт" underneath — the loudest thing in a portal, explaining to a person something
// they already knew. It is the client's own space now, exactly as Gmail and Slack put *you* in that
// corner; the therapist belongs inside the conversation, which is where the relationship actually is.
//
// The shell becomes a row at the same width at which the rail appears. It used to turn on only at
// 1024, so between 640 and 1024 the sticky rail sat on top of the content instead of beside it.
//
// A connected method is not a flat row either: it opens in place, its sections slide down and the
// neighbours move for it, and the host keeps drawing the chrome so the app never draws a second
// header of its own (Taras, 2026-09-19).
import { useCallback, useEffect, useLayoutEffect, useRef, useState, useSyncExternalStore, type ReactNode } from 'react';
import { createPortal } from 'react-dom';
import { clsx } from 'clsx';
import { Avatar } from '@/components/ui/Avatar';
import { Logo } from '@/components/layout/Logo';
import { IconChevron, IconDownload, IconFlag, IconGlobe, IconHeart, IconLook, IconMore, IconPeople, IconSkin, type IconProps } from '@/components/icons/Icons';
import { Sheet } from '@/components/ui/Sheet';
import { applyTheme, readTheme, SKIN_MODE, skinName, THEMES, useTheme, type Theme } from '@/lib/theme';
import { ambientPlay } from './ambient/Ambient';
import { useT } from '@/lib/i18n';
import { setQuiet, useQuiet } from '@/lib/quiet';
import type { Lang } from '@/lib/types';

export type NavItem = {
  key: string;
  label: string;
  icon: (p: IconProps) => ReactNode;
  badge?: number;
  /** A connected app: its sections open underneath instead of leading to a second menu inside a frame. */
  sections?: { id: string; label: string }[];
};

export function PortalShell({
  items, tab, onTab, me, crisis, exportUrl, wide, roomy, lang, setLang, section, onSection, onReport, onPeople, people, children,
}: {
  items: NavItem[];
  tab: string;
  onTab: (key: string) => void;
  /** Whose space this is. The person's own name — never the therapist's. */
  me: string;
  /** When it is hard: a corner of the shell, one tap, no confirmation. Never one of the places. */
  crisis: NavItem;
  exportUrl: string;
  wide?: boolean;
  /** A screen laid out in two columns: the day. Wider than a reading column, never edge to edge. */
  roomy?: boolean;
  lang: Lang;
  setLang: (l: Lang) => void;
  /** Which section of a connected app is open, so the sidebar can mark it. */
  section?: string;
  onSection?: (key: string, id: string) => void;
  onReport: () => void;
  /** Opens "my therapists": always there, because pairing a second card starts from inside it. */
  onPeople: () => void;
  people?: { therapist: string; unread: number }[];
  children: ReactNode;
}) {
  const theme = useTheme();
  const folded = useFolded();
  const { t } = useT();
  const main = useRef<HTMLElement>(null);
  const [typing, setTyping] = useState(false);
  // the tab changed: move the focus into the new screen. `aria-live` on <main> as well would make a
  // screen reader read the whole screen twice, so the focus is the only announcement.
  useEffect(() => { main.current?.focus({ preventScroll: true }); }, [tab]);
  // on a phone the on-screen keyboard covers a fixed bar, so while a field is focused the bar steps away
  useEffect(() => {
    const on = (e: FocusEvent) => {
      const el = e.target as HTMLElement | null;
      setTyping(!!el && (el.tagName === 'TEXTAREA' || (el.tagName === 'INPUT' && !['checkbox', 'radio', 'button', 'range'].includes((el as HTMLInputElement).type))));
    };
    const off = () => setTyping(false);
    document.addEventListener('focusin', on);
    document.addEventListener('focusout', off);
    return () => { document.removeEventListener('focusin', on); document.removeEventListener('focusout', off); };
  }, []);

  // the five the thumb gets: the first four, and then either the fifth place or wherever the person
  // actually is — a connected app past the ceiling is otherwise reachable only by typing its hash
  // With six or more places the fifth slot is «Ще», and the rest open from it in a sheet — a place
  // that is not one of the first four used to be reachable on a phone only while it was already open.
  const overflow = items.length > 5;
  const phoneItems = overflow ? items.slice(0, 4) : items;
  const rest = overflow ? items.slice(4) : [];
  const [more, setMore] = useState(false);
  const restActive = rest.some((i) => i.key === tab);

  return (
    <div className="min-h-dvh sm:flex">
      <a href="#portal-main" className="sr-only focus:not-sr-only focus:absolute focus:left-3 focus:top-3 focus:z-50 focus:pill focus:bg-cta focus:px-4 focus:py-2 focus:text-cta-ink">
        {t('portal.skipToContent')}
      </a>

      {/* phone: your own space, help within reach, and the menu — nothing competing for the top */}
      <header data-shell-top className="sticky top-0 z-30 flex items-center gap-1 border-b border-line bg-panel px-3 py-2.5 sm:hidden"
        style={{ paddingTop: 'calc(10px + env(safe-area-inset-top))' }}>
        <Me name={me} people={people} onPeople={onPeople} onReport={onReport} exportUrl={exportUrl} lang={lang} setLang={setLang} />
        <Corner item={crisis} active={tab === crisis.key} onClick={() => onTab(crisis.key)} />
        <Look />
      </header>

      {/* tablet and desktop: a rail that grows into a sidebar */}
      <aside data-wave-host data-shell-rail className="rail relative sticky top-0 hidden h-dvh flex-none flex-col overflow-hidden border-r border-line sm:flex sm:w-[76px] wide:w-[258px]">
        <header className="relative flex items-center gap-1.5 overflow-hidden px-3 py-4 wide:px-4">
          <Me name={me} people={people} onPeople={onPeople} onReport={onReport} exportUrl={exportUrl} lang={lang} setLang={setLang} wide />
          {/* The skin's emblem beside the name, an icon and nothing else: press the fir and a gust goes
              through the wood, the crescent and a star falls. It says what it does on hover, in a title. */}
          {SKIN_MODE[theme] && (
            <button type="button" onClick={ambientPlay} aria-label={t(`portal.skinPlay.${skinName(theme)}`)} title={t(`portal.skinPlay.${skinName(theme)}`)}
              className="hidden h-9 w-9 flex-none items-center justify-center pill text-primary transition-transform hover:scale-110 hover:bg-primary-soft active:scale-95 wide:flex">
              <IconSkin skin={skinName(theme)} size={19} active />
            </button>
          )}
        </header>
        {/* on the rail there is no room beside the name: the emblem sits under it */}
        {SKIN_MODE[theme] && (
          <div className="flex justify-center pb-1 wide:hidden">
            <button type="button" onClick={ambientPlay} aria-label={t(`portal.skinPlay.${skinName(theme)}`)} title={t(`portal.skinPlay.${skinName(theme)}`)}
              className="flex h-9 w-9 items-center justify-center pill text-primary transition-transform hover:scale-110 hover:bg-primary-soft active:scale-95">
              <IconSkin skin={skinName(theme)} size={19} active />
            </button>
          </div>
        )}
        <Nav items={items} tab={tab} onTab={onTab} section={section} onSection={onSection} />

        <div className="flex flex-col items-center gap-0.5 border-t border-line px-2 py-2.5 wide:items-stretch wide:px-3">
          <Corner item={crisis} active={tab === crisis.key} onClick={() => onTab(crisis.key)} wide />
          <Look wide />
          <button type="button" onClick={() => setFolded(!folded)} aria-pressed={folded} aria-label={t(folded ? 'portal.rail.open' : 'portal.rail.fold')} title={t(folded ? 'portal.rail.open' : 'portal.rail.fold')}
            className="hidden h-9 w-9 items-center justify-center pill text-text-3 transition-colors hover:bg-panel-2 hover:text-text md:flex wide:w-full wide:justify-start wide:px-3">
            <IconChevron size={16} className={clsx('transition-transform', folded ? 'rotate-90' : '-rotate-90')} />
            <span className="hidden pl-2 text-[13px] font-semibold wide:inline">{t('portal.rail.fold')}</span>
          </button>
          <div className="hidden items-center gap-1.5 px-2 pt-1.5 text-[11px] text-text-3 wide:flex">
            <Logo size={17} className="text-brand" /> <span className="font-semibold tracking-[.14em]">LYRA</span>
          </div>
        </div>
      </aside>

      <main id="portal-main" data-shell-main ref={main} tabIndex={-1} className="min-w-0 flex-1 outline-none">
        <div className={clsx('mx-auto grid w-full gap-4 px-3 py-4 pb-[calc(76px+env(safe-area-inset-bottom))] sm:px-5 sm:py-6 sm:pb-8 [&>*]:min-w-0',
          // a place laid out as a bento fills the window up to a width a line of tiles still reads at;
          // 1080 was an island in the middle of a 2000-pixel screen
          // an app gets the same column as the portal's own places: «max-w-none» let it run to the edge of
          // the window while its own ceiling kept it in the corner
          wide || roomy ? 'max-w-[1560px] wide:px-8 xl:px-10' : 'max-w-[920px]')}>
          {children}
        </div>
      </main>

      {/* phone only: the bar lives where a thumb reaches, and only where there is a thumb */}
      <nav data-shell-bar className={clsx('fixed inset-x-0 bottom-0 z-30 border-t border-line bg-panel transition-transform sm:hidden',
        typing && 'translate-y-full')}
        style={{ paddingBottom: 'env(safe-area-inset-bottom)' }} aria-label={t('portal.nav')}>
        {/* Five is the ceiling a thumb can aim at; a sixth would be sixty-two pixels of truncated
            label. The overflow used to "stay in the sidebar", except that on a phone there is no
            sidebar — a second connected app simply disappeared. The fifth slot carries whatever is
            open when it is one of the extras, so no place is unreachable. */}
        <div className="mx-auto flex max-w-xl">
          {phoneItems.map((it) => (
            <button key={it.key} onClick={() => onTab(it.key)} aria-current={tab === it.key ? 'page' : undefined} aria-label={it.label}
              className={clsx('relative flex flex-1 flex-col items-center gap-1 py-2 text-[11px] font-semibold transition-colors',
                tab === it.key ? 'text-primary' : 'text-text-3')}>
              <span className={clsx('flex h-8 w-14 items-center justify-center pill transition-colors', tab === it.key && 'bg-primary-soft')}>
                <it.icon size={21} active={tab === it.key} />
              </span>
              <span className="max-w-full truncate px-0.5">{it.label}</span>
              {!!it.badge && it.badge > 0 && <span className="absolute right-[18%] top-0.5 pill bg-primary px-1.5 text-[10px] font-bold leading-4 text-on-primary">{it.badge}</span>}
            </button>
          ))}
          {overflow && (
            <button type="button" onClick={() => setMore(true)} aria-haspopup="dialog" aria-expanded={more}
              aria-label={restActive ? rest.find((i) => i.key === tab)!.label : t('portal.more')}
              className={clsx('relative flex flex-1 flex-col items-center gap-1 py-2 text-[11px] font-semibold transition-colors', restActive ? 'text-primary' : 'text-text-3')}>
              <span className={clsx('flex h-8 w-14 items-center justify-center pill transition-colors', restActive && 'bg-primary-soft')}>
                {restActive ? (() => { const It = rest.find((i) => i.key === tab)!.icon; return <It size={21} active />; })() : <IconMore size={21} />}
              </span>
              <span className="max-w-full truncate px-0.5">{restActive ? rest.find((i) => i.key === tab)!.label : t('portal.more')}</span>
              {rest.some((i) => (i.badge ?? 0) > 0) && !restActive && <span className="absolute right-[18%] top-0.5 h-2.5 w-2.5 pill bg-primary" />}
            </button>
          )}
        </div>
      </nav>
      <Sheet open={more} onOpenChange={setMore} title={t('portal.more')}>
        <div className="grid gap-1">
          {rest.map((it) => (
            <button key={it.key} type="button" onClick={() => { setMore(false); onTab(it.key); }} aria-current={tab === it.key ? 'page' : undefined}
              className={clsx('flex items-center gap-3 rounded-inner px-3 py-3 text-left text-[15px] font-semibold transition-colors', tab === it.key ? 'bg-primary-soft text-primary' : 'hover:bg-panel-2')}>
              <it.icon size={22} active={tab === it.key} />
              <span className="min-w-0 flex-1 truncate">{it.label}</span>
              {!!it.badge && it.badge > 0 && <span className="pill bg-primary px-2 text-[11px] font-bold leading-5 text-on-primary">{it.badge}</span>}
            </button>
          ))}
        </div>
      </Sheet>
    </div>
  );
}

/**
 * The navigation, with one moving mark.
 *
 * A single line slides to whatever is current instead of a highlight appearing out of nowhere — the
 * eye follows one object, which is the whole trick behind navigation that feels alive. It is placed,
 * not animated, on the first paint and whenever motion is not welcome, and while a section is closed
 * it belongs to that section's header rather than to a child nobody can see.
 */
function Nav({ items, tab, onTab, section, onSection }: {
  items: NavItem[]; tab: string; onTab: (k: string) => void;
  section?: string; onSection?: (key: string, id: string) => void;
}) {
  const { t } = useT();
  const box = useRef<HTMLElement>(null);
  const [mark, setMark] = useState<{ top: number; height: number; left: number; width: number } | null>(null);
  const [moving, setMoving] = useState(false);
  // a section that has sections of its own remembers whether the person left it open
  // sections only exist from 1024 up; below that the mark must stay on the row itself, or it is
  // measured against a `display: none` child and collapses to nothing
  const wide = useWide();
  const [open, setOpen] = useState<Record<string, boolean>>(() => {
    try { return JSON.parse(localStorage.getItem('portal.open') || '{}'); } catch { return {}; }
  });
  // the default is "open while you are inside it", so the first press has to negate *that*, not the
  // absent stored value — `!undefined` is `true`, which is why closing it did nothing at all
  const toggle = (key: string, fallback: boolean) => setOpen((o) => {
    const next = { ...o, [key]: !(o[key] ?? fallback) };
    try { localStorage.setItem('portal.open', JSON.stringify(next)); } catch { /* private mode */ }
    return next;
  });

  useLayoutEffect(() => {
    const nav = box.current;
    const el = nav?.querySelector<HTMLElement>('[data-mark="true"]');
    if (!nav || !el) { setMark(null); return; }
    // measured against the nav itself: a row sits inside its own positioned wrapper, so offsetTop
    // would be measured from the wrong box and the mark would land at the top of every group
    // left and width too: a section's children are indented, and a mark pinned to the nav's own
    // gutters sat thirty pixels left of the row it was marking and swallowed the guide line
    const measure = () => {
      const now = nav.querySelector<HTMLElement>('[data-mark="true"]');
      if (!now) { setMark(null); return; }
      const r = now.getBoundingClientRect(), nr = nav.getBoundingClientRect();
      setMark({
        top: r.top - nr.top + nav.scrollTop,
        height: r.height,
        left: r.left - nr.left,
        width: r.width,
      });
    };
    measure();
    // the mark is placed on the first measurement and glides only afterwards
    const id = window.setTimeout(() => setMoving(true), 60);
    // three things move the rows under the mark after it has been placed: a resize, a section list
    // arriving from the app over the bridge, and the webfont landing and changing every row's height
    const ro = new ResizeObserver(measure);
    ro.observe(nav);
    document.fonts?.ready.then(measure).catch(() => {});
    return () => { window.clearTimeout(id); ro.disconnect(); };
  }, [tab, section, items.length, open]);

  return (
    <nav ref={box} className="relative flex min-h-0 flex-1 flex-col gap-0.5 overflow-y-auto px-2 py-1 wide:px-3" aria-label={t('portal.nav')}>
      {mark && (
        <span aria-hidden className={clsx('nav-mark', moving && 'is-moving')}
          style={{ transform: `translate(${mark.left}px, ${mark.top}px)`, height: mark.height, width: mark.width }} />
      )}
      {items.map((it) => {
        const here = tab === it.key;
        const expandable = wide && !!it.sections?.length;
        const shown = expandable && (open[it.key] ?? here);
        // while the sections are closed the mark belongs to the row itself, not to a child nobody sees
        const marked = here && !(expandable && shown && section);
        return (
          <div key={it.key} className="relative">
            {/* the row goes to the app; the chevron opens its sections. One control doing both meant
                `aria-expanded` announced a state the click never changed — a screen-reader user
                pressed "expand" and got navigation instead. */}
            <div className="relative flex items-center">
              <button onClick={() => onTab(it.key)}
                aria-current={here ? 'page' : undefined} title={it.label}
                data-mark={marked ? 'true' : undefined}
                className={clsx('relative z-10 flex min-h-[42px] w-full items-center gap-3 rounded-inner px-2.5 py-2 text-[14px] font-semibold transition-colors wide:px-3',
                  'justify-center wide:justify-start',
                  here ? 'text-primary' : 'text-text-2 hover:text-text')}>
                <span className="relative flex-none">
                  <it.icon size={21} active={here} />
                  {!!it.badge && it.badge > 0 && <span className="absolute -right-2 -top-1.5 pill bg-primary px-1 text-[10px] font-bold leading-4 text-on-primary wide:hidden">{it.badge}</span>}
                </span>
                <span className="min-w-0 flex-1 truncate text-left sr-only wide:not-sr-only">{it.label}</span>
                {!!it.badge && it.badge > 0 && <span className="hidden flex-none pill bg-primary px-1.5 text-[11px] font-bold leading-5 text-on-primary wide:block">{it.badge}</span>}
                {expandable && <span className="hidden w-7 flex-none wide:block" aria-hidden />}
              </button>
              {expandable && (
                <button onClick={() => toggle(it.key, here)} aria-expanded={shown} aria-controls={`sec-${it.key}`}
                  aria-label={t(shown ? 'portal.collapse' : 'portal.expand', { name: it.label })}
                  className="absolute right-1 z-20 hidden h-8 w-8 items-center justify-center pill text-text-3 transition-colors hover:bg-panel-2 hover:text-text wide:flex">
                  <IconChevron size={16} className={clsx('transition-transform', shown && 'rotate-180')} />
                </button>
              )}
            </div>

            {/* The open state is a style, not a second utility class: as two single-class selectors
                `grid-rows-[0fr]` and `grid-rows-[1fr]` have equal specificity, so whichever Tailwind
                happened to emit last won — and the section stayed collapsed whatever the state said. */}
            {expandable && (
              <div id={`sec-${it.key}`} role="group" aria-label={it.label}
                inert={!shown ? true : undefined}
                style={{ gridTemplateRows: shown ? '1fr' : '0fr' }}
                className="hidden transition-[grid-template-rows] duration-200 ease-[cubic-bezier(.05,.7,.1,1)] wide:grid">
                <div className="min-h-0 overflow-hidden">
                  <div className="ml-[22px] grid gap-0.5 border-l border-line py-1 pl-2">
                    {it.sections!.map((s, i) => {
                      const on = here && section === s.id;
                      return (
                        <button key={s.id} onClick={() => onSection?.(it.key, s.id)}
                          data-mark={on ? 'true' : undefined}
                          style={{ transitionDelay: shown ? `${i * 40}ms` : '0ms' }}
                          className={clsx('relative z-10 flex min-h-[34px] items-center rounded-field px-2.5 text-left text-[13px] font-medium transition-[color,opacity,transform] duration-200',
                            shown ? 'translate-y-0 opacity-100' : '-translate-y-1 opacity-0',
                            on ? 'font-semibold text-primary' : 'text-text-3 hover:text-text-2')}>
                          {s.label}
                        </button>
                      );
                    })}
                  </div>
                </div>
              </div>
            )}
          </div>
        );
      })}
    </nav>
  );
}

/**
 * Whose space this is — and everything that belongs to the person rather than to the screen.
 *
 * With one therapist it is simply their name; with more than one it also says which card this is,
 * because the real failure mode of several accounts is never knowing which one you are looking at
 * (Google's own warning about its switcher). Tapping it opens the account: the therapists, the
 * language, the copy of the data that is theirs by right, and the way to tell us something is broken.
 */
function Me({ name, people, onPeople, onReport, exportUrl, lang, setLang, wide }: {
  name: string;
  people?: { therapist: string; unread: number }[];
  onPeople: () => void;
  onReport: () => void;
  exportUrl: string;
  lang: Lang;
  setLang: (l: Lang) => void;
  wide?: boolean;
}) {
  const { t } = useT();
  const [open, setOpen] = useState(false);
  const close = useCallback(() => setOpen(false), []);
  const box = useAwayClose(open, close);
  const trigger = useRef<HTMLButtonElement>(null);
  const here = people?.[0];
  const elsewhere = (people ?? []).slice(1).reduce((a, p) => a + (p.unread ?? 0), 0);

  return (
    <div ref={box} className="relative min-w-0 flex-1">
      <button ref={trigger} type="button" onClick={() => setOpen((o) => !o)} aria-expanded={open} aria-haspopup="menu"
        aria-label={t('portal.account')}
        className="flex w-full min-w-0 items-center gap-2 pill py-1 pr-1.5 transition-colors hover:bg-panel-2">
        <Avatar name={name} size="sm" />
        <span className={clsx('min-w-0 flex-1 px-0.5 text-left', wide && 'hidden wide:block')}>
          <span className="block truncate text-[14px] font-semibold leading-tight">{name}</span>
          {/* only when this person actually has more than one card: with one, the name under their own
              name is the therapist's, in a case Ukrainian cannot build from a template («з Демо
              Терапевт»), and it is the fourth copy of that name on the conversation screen */}
          {(people?.length ?? 0) > 1 && here
            && <span className="block truncate text-[11px] text-text-3">{t('people.with', { name: here.therapist })}</span>}
        </span>
        <span className={clsx('relative flex-none', wide && 'hidden wide:block')}>
          <IconChevron size={15} className="text-text-3" />
          {elsewhere > 0 && <span className="absolute -right-1 -top-1 h-2 w-2 pill bg-primary" />}
        </span>
      </button>

      {open && (
        <Pop from={trigger.current} side="below" width={248} onClose={close}>
          <button role="menuitem" onClick={() => { setOpen(false); onPeople(); }}
            className="flex w-full items-center gap-2 rounded-field px-2 py-2 text-left text-[13px] font-medium transition-colors hover:bg-panel-2">
            <IconPeople size={17} className="text-text-3" />
            <span className="flex-1">{t('people.title')}</span>
            {elsewhere > 0 && <span className="pill bg-primary px-1.5 text-[11px] font-bold leading-5 text-on-primary">{elsewhere}</span>}
          </button>

          <div className="flex items-center gap-2 rounded-field px-2 py-2 text-[13px] font-medium">
            <IconGlobe size={17} className="text-text-3" />
            <span className="flex-1" id="portal-lang">{t('portal.language')}</span>
            <span role="group" aria-labelledby="portal-lang" className="flex h-8 items-center pill bg-panel-2 p-0.5 text-[12px] font-bold">
              {(['uk', 'en'] as const).map((l) => (
                <button key={l} role="menuitemradio" onClick={() => setLang(l)} aria-checked={lang === l}
                  className={clsx('h-7 pill px-2.5 transition-colors', lang === l ? 'bg-cta text-cta-ink' : 'text-text-3')}>
                  {l.toUpperCase()}
                </button>
              ))}
            </span>
          </div>

          <div className="mt-1 border-t border-line pt-1">
            <a role="menuitem" href={exportUrl} download onClick={() => setOpen(false)}
              className="flex items-center gap-2 rounded-field px-2 py-2 text-[13px] font-medium transition-colors hover:bg-panel-2">
              <IconDownload size={17} className="text-text-3" />{t('portal.export')}
            </a>
            <button role="menuitem" onClick={() => { setOpen(false); onReport(); }}
              className="flex w-full items-center gap-2 rounded-field px-2 py-2 text-left text-[13px] font-medium transition-colors hover:bg-panel-2">
              <IconFlag size={17} className="text-text-3" />{t('portal.report')}
            </button>
          </div>
        </Pop>
      )}
    </div>
  );
}

/** Whether the sidebar is wide enough to open a section inside it. */
function useWide(): boolean {
  const folded = useFolded();
  const [wide, setWide] = useState(() => typeof window !== 'undefined'
    && window.matchMedia('(min-width: 1024px)').matches);
  useEffect(() => {
    const mq = window.matchMedia('(min-width: 1024px)');
    const on = () => setWide(mq.matches);
    mq.addEventListener('change', on);
    return () => mq.removeEventListener('change', on);
  }, []);
  return wide && !folded;
}

/**
 * Whether the person folded the sidebar down to its icons. Remembered per browser, like the skin;
 * written on the root so the stylesheet's `wide:` variant sees it before React does.
 */
const FOLD_KEY = 'lyra.rail.portal';
const foldListeners = new Set<() => void>();
function readFolded() { try { return localStorage.getItem(FOLD_KEY) === '1'; } catch { return false; } }
function setFolded(on: boolean) {
  try { localStorage.setItem(FOLD_KEY, on ? '1' : '0'); } catch { /* ignore */ }
  document.documentElement.toggleAttribute('data-rail', on);
  foldListeners.forEach((l) => l());
}
function useFolded(): boolean {
  return useSyncExternalStore((l: () => void) => { foldListeners.add(l); return () => { foldListeners.delete(l); }; }, readFolded, () => false);
}

/** When it is hard. Labelled wherever there is room: for a safety entry a name beats compactness. */
function Corner({ item, active, onClick, wide }: { item: NavItem; active: boolean; onClick: () => void; wide?: boolean }) {
  return (
    <button type="button" onClick={onClick} aria-current={active ? 'page' : undefined} title={item.label}
      className={clsx('flex h-10 items-center justify-center gap-2.5 pill transition-colors',
        active ? 'bg-danger-soft text-danger' : 'text-text-2 hover:bg-panel-2 hover:text-danger',
        wide ? 'w-full px-2 wide:justify-start wide:px-3' : 'w-10')}>
      <item.icon size={19} active={active} />
      <span className={clsx('text-[13px] font-semibold', wide ? 'sr-only wide:not-sr-only' : 'sr-only')}>{item.label}</span>
    </button>
  );
}

/**
 * The look, and only the look.
 *
 * This button used to hold six different kinds of thing — skins, motion, language, a data export, the
 * list of therapists and a way to report a bug — under a label that says "appearance". Taras called
 * that unconsidered UX and he was right; worse, the first attempt at fixing it made the pile bigger.
 * Everything about the account now lives under the person's own name, at the top, where every product
 * puts it. What is left here is what the word means.
 */
function Look({ wide }: { wide?: boolean }) {
  const { t } = useT();
  const [open, setOpen] = useState(false);
  const [theme, setTheme] = useState<Theme>(readTheme);
  const quiet = useQuiet();
  const close = useCallback(() => setOpen(false), []);
  const box = useAwayClose(open, close);
  const trigger = useRef<HTMLButtonElement>(null);
  const pick = (v: Theme) => { setTheme(v); applyTheme(v); };

  return (
    <div ref={box} className="relative">
      <button ref={trigger} onClick={() => setOpen((o) => !o)} aria-expanded={open} aria-haspopup="menu"
        className={clsx('flex h-10 items-center justify-center gap-2.5 pill text-text-2 transition-colors hover:bg-panel-2 hover:text-text',
          wide ? 'w-full px-2 wide:justify-start wide:px-3' : 'w-10')}>
        <IconLook size={19} />
        <span className={clsx('text-[13px] font-semibold', wide ? 'sr-only wide:not-sr-only' : 'sr-only')}>{t('portal.look')}</span>
      </button>
      {open && (
        <Pop from={trigger.current} side={wide ? 'above' : 'below'} width={292} onClose={close}>
          <div className="grid grid-cols-3 gap-1.5">
            {THEMES.map((value) => (
              <button key={value} role="menuitemradio" onClick={() => pick(value)}
                title={t(`portal.theme.${value}`)} aria-checked={theme === value}
                className={clsx('group grid gap-1 rounded-field p-1 transition-colors', theme === value ? 'bg-panel-3' : 'hover:bg-panel-2')}>
                <span className={clsx('skin-tile', theme === value && 'is-on')} data-tile={value} />
                <span className="truncate text-[11px] font-semibold text-text-3">{t(`portal.theme.${value}`)}</span>
              </button>
            ))}
          </div>
          {/* WCAG 2.2.2 asks for a visible way to stop motion nobody started; a system setting is not
              enough, because wanting a calm screen this evening is not wanting one always */}
          <label className="mt-2.5 flex cursor-pointer items-center gap-2 rounded-field border-t border-line px-1 pb-1 pt-3 text-[13px] font-medium">
            <span className="flex-1">{t('portal.quiet')}</span>
            <input type="checkbox" role="menuitemcheckbox" checked={quiet} onChange={(e) => setQuiet(e.target.checked)}
              className="h-4 w-4 accent-[var(--primary)]" />
          </label>
        </Pop>
      )}
    </div>
  );
}

/** Closing a popover on a click elsewhere or on Escape — the same behaviour in both corners. */
function useAwayClose(open: boolean, close: () => void) {
  const box = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!open) return;
    const away = (e: MouseEvent) => {
      const t = e.target as Node;
      // the menu itself lives at the end of <body>, so "inside" means either of the two
      if (box.current?.contains(t) || (t instanceof Element && t.closest('[data-pop]'))) return;
      close();
    };
    const esc = (e: KeyboardEvent) => { if (e.key === 'Escape') close(); };
    window.addEventListener('pointerdown', away, true);
    window.addEventListener('keydown', esc);
    return () => { window.removeEventListener('pointerdown', away, true); window.removeEventListener('keydown', esc); };
  }, [open, close]);
  return box;
}

/**
 * A menu that cannot be clipped by what it hangs from.
 *
 * Both of these used to be `absolute` children of the sidebar, and the sidebar is `overflow-hidden`
 * because the logo's wave has to stay inside it. So from 640px up the account menu — «Мої терапевти»,
 * the language, «Завантажити мої дані» — was cut off by the header above it and by the rail around it,
 * and the skin picker lost its fourth column and its «Тихий екран» row. On the 76px rail both were
 * gone altogether: the one screen where a person chooses a skin could not be opened on a tablet.
 *
 * It is drawn at the end of the document instead, placed from the trigger's measured box and kept
 * inside the viewport. `position: fixed` is the right frame here: both hosts are sticky, so the
 * trigger does not move under the page, and any scroll that could move it closes the menu.
 */
function Pop({ from, side, width, onClose, children }: {
  from: HTMLElement | null; side: 'below' | 'above'; width: number; onClose: () => void; children: ReactNode;
}) {
  const me = useRef<HTMLDivElement>(null);
  const [at, setAt] = useState<{ left: number; top: number } | null>(null);
  const place = useCallback(() => {
    if (!from) return;
    const r = from.getBoundingClientRect();
    // the trigger can stop being on screen while its menu is open — the sidebar is `hidden` below
    // 640, not unmounted, so it stays connected and measures as a zero box, which would drop the
    // menu into the top-left corner of the window
    if (!r.width && !r.height) { onClose(); return; }
    const margin = 8;
    // its own height, measured: a guessed one puts a short menu half a screen above its button
    const h = me.current?.offsetHeight ?? 0;
    const left = Math.min(Math.max(margin, r.left), window.innerWidth - width - margin);
    const top = side === 'below'
      ? Math.min(r.bottom + 6, Math.max(margin, window.innerHeight - h - margin))
      : Math.max(margin, r.top - 6 - h);
    setAt({ left, top });
  }, [from, side, width, onClose]);

  // twice on purpose: once to put it somewhere, and once with its height known
  useLayoutEffect(place, [place]);
  useLayoutEffect(() => { if (at) place(); }, [at === null, place]);   // eslint-disable-line react-hooks/exhaustive-deps

  // A menu that declares `role="menu"` has to behave like one: focus goes in when it opens, the
  // arrows walk it, and focus comes back to the button that opened it — but only when it is still
  // inside, so that clicking somewhere else does not have the page jump back here.
  useEffect(() => {
    itemsOf(me.current)[0]?.focus();
    return () => {
      const inside = me.current?.contains(document.activeElement);
      if (inside || document.activeElement === document.body) from?.focus();
    };
  }, [from]);

  const walk = (e: React.KeyboardEvent) => {
    const items = itemsOf(me.current);
    const at0 = items.indexOf(document.activeElement as HTMLElement);
    const step = e.key === 'ArrowDown' ? 1 : e.key === 'ArrowUp' ? -1 : 0;
    if (step) {
      e.preventDefault();
      items[(at0 + step + items.length) % items.length]?.focus();
    } else if (e.key === 'Home') { e.preventDefault(); items[0]?.focus(); }
    else if (e.key === 'End') { e.preventDefault(); items[items.length - 1]?.focus(); }
  };
  useEffect(() => {
    const again = () => place();
    // the page moving under a fixed menu is a reason to close it; the menu's own overflow scrolling
    // is not — and in the capture phase both arrive at the same listener
    const away = (e: Event) => {
      const t = e.target;
      if (t instanceof Element && t.closest('[data-pop]')) return;
      onClose();
    };
    window.addEventListener('resize', again);
    window.addEventListener('scroll', away, true);
    return () => { window.removeEventListener('resize', again); window.removeEventListener('scroll', away, true); };
  }, [place, onClose]);

  return createPortal(
    <div ref={me} data-pop role="menu" onKeyDown={walk}
      style={{ position: 'fixed', left: at?.left ?? -9999, top: at?.top ?? -9999, width, maxHeight: 'calc(100dvh - 16px)' }}
      className="z-50 overflow-y-auto rounded-card border border-line bg-panel p-3 [box-shadow:var(--shadow-lg)] pop-in">
      {children}
    </div>,
    document.body,
  );
}

/** Every focusable thing inside a popover, in the order a person would reach them. */
function itemsOf(root: HTMLElement | null): HTMLElement[] {
  return root ? [...root.querySelectorAll<HTMLElement>('a[href], button:not([disabled]), input:not([disabled])')] : [];
}

export { IconHeart as CrisisIcon };
