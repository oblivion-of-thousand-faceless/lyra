/**
 * Choosing a day.
 *
 * `<input type="date">` looked like one line of code and cost the product a screen. The popup it
 * opens belongs to the browser: it is painted in the browser's own light or dark, it ignores every
 * token a skin sets, its month names follow the *operating system's* locale rather than the one the
 * person chose in the product, and there is no way to put anything of ours inside it — not «сьогодні»,
 * not a working day, not a reason a date is refused. On a night skin, clicking the date of a session
 * threw a white rectangle over the record. `[color-scheme:dark]` only repaints Chrome's own widget
 * and does nothing in Firefox or Safari.
 *
 * So the calendar is ours: drawn from the same tokens as everything around it, Monday-first, in the
 * product's language, with the days a caller refuses greyed out rather than silently rejected on
 * save, and with the shortcuts that matter for the field it sits in — a session is almost always
 * written on the day it happened or the day after.
 *
 * The text field stays a text field: a person who types faster than they point still types
 * `21.09` and is understood.
 */
import { clsx } from 'clsx';
import * as Pop from '@radix-ui/react-popover';
import { useEffect, useId, useMemo, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { fmtDate, todayISO, weekdayShort } from '../../lib/format';
import { useT } from '../../lib/i18n';
import { IconBack } from '../icons/Icons';

/** `yyyy-MM-dd` ⇄ a Date at local midnight. Never `new Date(iso)`, which reads the string as UTC. */
export function parseDay(iso: string): Date | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(iso)) return null;
  const d = new Date(`${iso}T00:00:00`);
  return Number.isNaN(d.getTime()) ? null : d;
}

export function dayISO(d: Date): string {
  const m = `${d.getMonth() + 1}`.padStart(2, '0');
  const day = `${d.getDate()}`.padStart(2, '0');
  return `${d.getFullYear()}-${m}-${day}`;
}

function shift(iso: string, days: number): string {
  const d = parseDay(iso) ?? new Date();
  d.setDate(d.getDate() + days);
  return dayISO(d);
}

/**
 * What a person typed, as a day.
 *
 * Accepts what people actually write in a field that already shows them a date: `21.09`, `21.09.26`,
 * `21/09/2026`, `2026-09-21`, and `21 9`. A bare day or a day and month take the year — and the
 * month — from the date already in the field, because that is the edit somebody is making when they
 * select the text and type two digits.
 */
export function readTyped(text: string, near: string): string | null {
  const raw = text.trim();
  const parts = raw.split(/[^\d]+/).filter(Boolean).map(Number);
  if (parts.length === 0) return null;
  const base = parseDay(near) ?? new Date();
  let [a, b, c] = parts;
  // `2026-09-21` arrives the other way round. The head is a year because it is written as four digits
  // *and* is a year — not because the whole string is long. The test was on length, so «0026-09-21»
  // was eight characters' worth of "this must be ISO" and came back as 26 September 2021 rather than
  // being refused. Two digits stay day-first, which is how «26.09.21» is read in this language.
  if (parts.length === 3 && /^\d{4}\D/.test(raw) && a >= 1900) [a, b, c] = [parts[2], parts[1], parts[0]];
  const day = a;
  const month = b ?? base.getMonth() + 1;
  let year = c ?? base.getFullYear();
  if (year < 100) year += 2000;
  if (day < 1 || day > 31 || month < 1 || month > 12 || year < 1900 || year > 2999) return null;
  const d = new Date(year, month - 1, day);
  // 31 February is not a date; the constructor would roll it into March
  return d.getMonth() === month - 1 && d.getDate() === day ? dayISO(d) : null;
}

type Preset = { label: string; day: string };

export type Variant = 'field' | 'pill' | 'soft' | 'compact';

const SHELL: Record<Variant, string> = {
  field: 'w-full rounded-field border border-line-strong bg-panel h-10 pl-3 pr-9 text-[15px] transition-shadow focus:border-primary focus:ring-4 focus:ring-primary-soft',
  pill: 'w-[9.25rem] bg-transparent pr-6 font-semibold text-text',
  soft: 'h-10 w-40 pill border-0 bg-panel-2 pl-4 pr-9 text-[14px] focus:ring-4 focus:ring-primary-soft',
  compact: 'h-8 w-[7.5rem] rounded-field border border-line-strong bg-panel pl-2 pr-7 text-xs',
};
/** Where the calendar mark sits inside each shell. */
const MARK: Record<Variant, string> = {
  field: 'right-1 h-8 w-8', pill: 'right-0 h-5 w-5', soft: 'right-1.5 h-7 w-7', compact: 'right-0.5 h-7 w-6',
};

export type DatePickerProps = {
  value: string;
  onChange: (day: string) => void;
  /** Earliest and latest day that may be chosen, inclusive. Both are `yyyy-MM-dd`. */
  min?: string;
  max?: string;
  /** Days the calendar shows but refuses — a weekday the practice does not work, for example. */
  allow?: (day: string) => boolean;
  label?: string;
  presets?: 'session' | 'due' | 'none';
  /**
   * Where the control sits, not how it looks: `field` is a form cell, `pill` sits inside a Pill and
   * carries nothing of its own, `soft` is a filled capsule in a composer row, `compact` is the small
   * cell at the end of a list row.
   */
  variant?: Variant;
  /** How the chosen day reads in the closed control. */
  pattern?: string;
  className?: string;
  id?: string;
  disabled?: boolean;
  placeholder?: string;
  /** For a form read with `FormData`: the chosen day also travels in a hidden input of this name. */
  name?: string;
};

export function DatePicker({
  value, onChange, min, max, allow, label, presets = 'none',
  variant = 'field', pattern = 'd MMM yyyy', className, id, disabled, placeholder, name,
}: DatePickerProps) {
  const { t, lang } = useT();
  const auto = useId();
  const fieldId = id ?? auto;
  const [open, setOpen] = useState(false);
  const [text, setText] = useState('');
  const [typing, setTyping] = useState(false);
  const wrap = useRef<HTMLDivElement>(null);
  // When the calendar unmounts, Radix's focus scope blurs and re-focuses the field — which is the
  // very event that opens it. Escape closed the popup and the same frame opened it again, so the
  // calendar could not be dismissed from the keyboard at all. A deliberate close is remembered for
  // long enough that the focus it hands back does not count as a new one.
  const closedAt = useRef(0);
  const close = () => { closedAt.current = Date.now(); setOpen(false); };
  /**
   * Is this event ours? The field is outside the popup's content, so Radix counts every click and
   * every focus in it as an interaction outside and dismisses. Asked through the DOM rather than
   * through `wrap.current`, because the ref goes through `Pop.Anchor asChild` and was null exactly
   * when it was needed — which made the calendar dismiss itself in the frame it opened in, and then
   * reopen from the focus Radix handed back, over and over.
   */
  const mine = (target: EventTarget | null) =>
    target instanceof Element && target.closest(`[data-lyra-field="${CSS.escape(fieldId)}"]`) !== null;

  const shown = typing ? text : value ? fmtDate(value, lang, pattern) : '';

  const commit = (raw: string) => {
    setTyping(false);
    // An empty field is an answer. `<input type="date">` had a way back to "no date" and this did
    // not, so a `due_on` entered by mistake — a column whose whole point is that it may be null —
    // could never be taken off again.
    if (!raw.trim()) { if (value) onChange(''); return; }
    const day = readTyped(raw, value || todayISO());
    if (day && inRange(day, min, max) && (!allow || allow(day))) onChange(day);
  };

  return (
    <Pop.Root open={open} onOpenChange={(o) => (o ? setOpen(true) : close())}>
      <Pop.Anchor asChild>
      <div ref={wrap} data-lyra-field={fieldId} className={clsx('relative flex items-center', variant === 'field' && 'w-full', className)}>
        <input
          id={fieldId}
          aria-label={label}
          value={shown}
          placeholder={placeholder ?? t('date.placeholder')}
          disabled={disabled}
          inputMode="numeric"
          autoComplete="off"
          role="combobox"
          aria-expanded={open}
          aria-haspopup="grid"
          aria-controls={open ? `${fieldId}-calendar` : undefined}
          onFocus={() => { if (!disabled && Date.now() - closedAt.current > 250) setOpen(true); }}
          onChange={(e) => { setTyping(true); setText(e.target.value); }}
          onBlur={(e) => commit(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter') { e.preventDefault(); commit((e.target as HTMLInputElement).value); }
            if (e.key === 'ArrowDown') {
              e.preventDefault();
              setOpen(true);
              // the caret stays in the field while the calendar is merely open; one press down steps into it
              requestAnimationFrame(() => document.querySelector<HTMLElement>(
                `[data-lyra-calendar="${CSS.escape(fieldId)}"] [role="gridcell"][tabindex="0"]`)?.focus());
            }
            if (e.key === 'Escape') { setTyping(false); close(); }
          }}
          className={clsx('tabular-nums outline-none placeholder:text-text-3 disabled:opacity-60', SHELL[variant])}
        />
        <Pop.Trigger asChild>
          <button
            type="button"
            disabled={disabled}
            aria-label={t('date.open')}
            tabIndex={-1}
            className={clsx('absolute grid place-items-center rounded-field text-text-3 transition-colors hover:text-text disabled:opacity-60', MARK[variant])}
          >
            <CalendarMark size={variant === 'pill' || variant === 'compact' ? 14 : 16} />
          </button>
        </Pop.Trigger>
        {name && <input type="hidden" name={name} value={value} />}
      </div>
      </Pop.Anchor>
      <Pop.Portal>
        <Pop.Content
          align="start"
          sideOffset={6}
          collisionPadding={12}
          // the day already chosen is where a keyboard lands, not the «previous month» arrow:
          // Radix focuses the first focusable child, and that is one tab away from the grid
          data-lyra-calendar={fieldId}
          // the caret stays where the person put it: the field is still a field while the calendar is open
          onOpenAutoFocus={(e) => e.preventDefault()}
          onCloseAutoFocus={(e) => e.preventDefault()}
          onInteractOutside={(e) => { if (mine(e.target)) e.preventDefault(); }}
          // the caret is in the field, which is outside the content: without this the calendar
          // dismissed itself in the same frame it opened in
          onFocusOutside={(e) => { if (mine(e.target)) e.preventDefault(); }}
          className="z-50 w-[19rem] rounded-card border border-line bg-panel [box-shadow:var(--shadow-lg)] pop-in"
        >
          <Month
            gridId={`${fieldId}-calendar`}
            value={value}
            min={min}
            max={max}
            allow={allow}
            presets={presets}
            onPick={(day) => { onChange(day); setTyping(false); close(); }}
          />
        </Pop.Content>
      </Pop.Portal>
    </Pop.Root>
  );
}

function inRange(day: string, min?: string, max?: string): boolean {
  return (!min || day >= min) && (!max || day <= max);
}

/**
 * The grid itself, also exported: a screen that always shows a calendar (the reschedule sheet) puts
 * it inline instead of behind a trigger, and then there is one calendar in the product, not two.
 */
export function Month({ value, min, max, allow, presets = 'none', onPick, className, gridId, marks }: {
  value: string;
  min?: string;
  max?: string;
  allow?: (day: string) => boolean;
  presets?: 'session' | 'due' | 'none';
  onPick: (day: string) => void;
  className?: string;
  /** So the field that opened it can name it in `aria-controls`. */
  gridId?: string;
  /** What lies on a day, as small marks under its number: `open` is not done yet, `done` is. */
  marks?: (day: string) => { open: number; done: number } | undefined;
}) {
  const { t, lang } = useT();
  const today = todayISO();
  const anchor = value || today;
  // which month is on screen — it follows the value, but a person browsing away from it stays there
  const [cursor, setCursor] = useState(() => anchor.slice(0, 7));
  useEffect(() => { setCursor(anchor.slice(0, 7)); }, [anchor]);
  // the day the arrow keys are on; only ever one cell in the grid is tabbable
  const [focus, setFocus] = useState<string>(anchor);
  const grid = useRef<HTMLDivElement>(null);
  const moved = useRef(false);

  const weeks = useMemo(() => buildWeeks(parseDay(`${cursor}-01`) ?? new Date()), [cursor]);

  const usable = (day: string) => inRange(day, min, max) && (!allow || allow(day));

  // focus follows the arrow keys, but only after a key has actually moved it: stealing focus on open
  // would pull the caret out of the text field for somebody who is typing the date
  useEffect(() => {
    if (!moved.current) return;
    moved.current = false;
    grid.current?.querySelector<HTMLElement>(`[data-day="${focus}"]`)?.focus();
  }, [focus]);

  const step = (days: number) => {
    // `.focus()` on a disabled button does nothing, so walking into a refused day left the caret
    // where it was and every further press went further into territory nobody can see. The first
    // usable day in that direction is where it stops.
    let next = shift(focus, days);
    for (let i = 0; i < 400 && !usable(next); i += 1) next = shift(next, days > 0 ? 1 : -1);
    if (!usable(next)) return;
    moved.current = true;
    setCursor(next.slice(0, 7));
    setFocus(next);
  };

  const onKey = (e: React.KeyboardEvent) => {
    const by: Record<string, number> = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 };
    if (e.key in by) { e.preventDefault(); step(by[e.key]); return; }
    if (e.key === 'PageUp' || e.key === 'PageDown') {
      e.preventDefault();
      const d = parseDay(focus) ?? new Date();
      d.setMonth(d.getMonth() + (e.key === 'PageUp' ? -1 : 1));
      moved.current = true;
      setCursor(dayISO(d).slice(0, 7));
      setFocus(dayISO(d));
      return;
    }
    if (e.key === 'Home' || e.key === 'End') {
      e.preventDefault();
      const d = parseDay(focus) ?? new Date();
      const iso = e.key === 'Home'
        ? shift(focus, -((d.getDay() + 6) % 7))
        : shift(focus, 6 - ((d.getDay() + 6) % 7));
      moved.current = true;
      setCursor(iso.slice(0, 7));
      setFocus(iso);
    }
  };

  const jump = (months: number) => {
    const d = parseDay(`${cursor}-01`) ?? new Date();
    d.setMonth(d.getMonth() + months);
    const next = dayISO(d).slice(0, 7);
    setCursor(next);
    // The focus has to come along, or the grid has no tabbable cell at all: every cell carries
    // `tabIndex={day === focus ? 0 : -1}`, and after one press of «Наступний місяць» the focused day
    // was in a month that is no longer drawn. Tab skipped all forty-two, and ArrowDown from the field
    // had nothing to reach.
    if (!focus.startsWith(next)) setFocus(`${next}-01`);
  };

  const shortcuts: Preset[] = presets === 'session'
    ? [{ label: t('common.today'), day: today }, { label: t('common.yesterday'), day: shift(today, -1) }]
    : presets === 'due'
      ? [{ label: t('common.tomorrow'), day: shift(today, 1) }, { label: t('date.inWeek'), day: shift(today, 7) }]
      : [];

  // a month whose every day is refused would leave a person pressing an arrow with nothing changing
  const anyUsable = weeks.flat().some((d) => d.slice(0, 7) === cursor && usable(d));

  return (
    <div className={clsx('pad grid gap-3', className)}>
      <div className="flex items-center gap-1">
        <button type="button" onClick={() => jump(-1)} aria-label={t('date.prevMonth')}
          className="grid h-8 w-8 place-items-center rounded-field text-text-2 transition-colors hover:bg-panel-3 hover:text-text">
          <IconBack size={16} />
        </button>
        <div aria-live="polite" className="flex-1 text-center text-sm font-semibold capitalize">
          {fmtDate(`${cursor}-01`, lang, 'LLLL yyyy')}
        </div>
        <button type="button" onClick={() => jump(1)} aria-label={t('date.nextMonth')}
          className="grid h-8 w-8 place-items-center rounded-field text-text-2 transition-colors hover:bg-panel-3 hover:text-text">
          <IconBack size={16} className="rotate-180" />
        </button>
      </div>

      <div>
        <div className="grid grid-cols-7 gap-0.5" aria-hidden="true">
          {[0, 1, 2, 3, 4, 5, 6].map((i) => (
            <div key={i} className="label py-1 text-center text-[11px] font-semibold text-text-3">
              {weekdayShort(t, i === 6 ? 7 : i + 1)}
            </div>
          ))}
        </div>
        <div ref={grid} id={gridId} role="grid" aria-label={fmtDate(`${cursor}-01`, lang, 'LLLL yyyy')}
          onKeyDown={onKey} className="grid grid-cols-7 gap-0.5">
          {weeks.flat().map((day) => {
            const here = day.slice(0, 7) === cursor;
            const on = day === value;
            const ok = usable(day);
            return (
              <button
                key={day}
                type="button"
                role="gridcell"
                data-day={day}
                aria-selected={on}
                aria-current={day === today ? 'date' : undefined}
                aria-label={fmtDate(day, lang, 'EEEE, d MMMM yyyy')}
                disabled={!ok}
                tabIndex={day === focus ? 0 : -1}
                onFocus={() => setFocus(day)}
                onClick={() => onPick(day)}
                className={clsx(
                  'relative grid h-9 place-items-center rounded-field text-[13px] tabular-nums transition-colors',
                  'focus-visible:ring-4 focus-visible:ring-primary-soft focus-visible:outline-none',
                  on ? 'bg-cta font-bold text-cta-ink'
                    : !ok ? 'text-text-3 opacity-40'
                      : here ? 'text-text hover:bg-panel-3'
                        : 'text-text-3 hover:bg-panel-3',
                )}
              >
                {Number(day.slice(8))}
                {(() => {
                  const m = marks?.(day);
                  if (m && (m.open || m.done)) return (
                    <span aria-hidden="true" className="absolute bottom-1 flex gap-0.5">
                      {Array.from({ length: Math.min(3, m.open) }, (_, i) => <span key={`o${i}`} className={clsx('h-1 w-1 pill', on ? 'bg-cta-ink' : 'bg-primary')} />)}
                      {Array.from({ length: Math.min(3 - Math.min(3, m.open), m.done) }, (_, i) => <span key={`d${i}`} className={clsx('h-1 w-1 pill', on ? 'bg-cta-ink/60' : 'bg-success')} />)}
                    </span>
                  );
                  return day === today && !on ? <span aria-hidden="true" className="absolute bottom-1 h-1 w-1 pill bg-primary" /> : null;
                })()}
              </button>
            );
          })}
        </div>
      </div>

      {!anyUsable && <div className="text-center text-xs text-text-3">{t('date.noneThisMonth')}</div>}

      {shortcuts.length > 0 && (
        <div className="flex flex-wrap gap-1.5 border-t border-line pt-3">
          {shortcuts.filter((p) => usable(p.day)).map((p) => (
            <button key={p.label} type="button" onClick={() => onPick(p.day)}
              className="pill bg-panel-2 px-3 py-1.5 text-xs font-semibold text-text-2 transition-colors hover:bg-panel-3 hover:text-text">
              {p.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}

/** Six rows of seven, Monday-first, always — a grid that changes height makes the popup jump. */
function buildWeeks(first: Date): string[][] {
  const start = new Date(first);
  start.setDate(1 - ((first.getDay() + 6) % 7));
  return Array.from({ length: 6 }, (_, w) =>
    Array.from({ length: 7 }, (_, d) => {
      const day = new Date(start);
      day.setDate(start.getDate() + w * 7 + d);
      return dayISO(day);
    }));
}

/** The mark on the trigger: a page with a bound, not the library's twelve-line grid. */
function CalendarMark({ size = 16 }: { size?: number }) {
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} fill="none" aria-hidden="true"
      strokeWidth={(1.75 * 24) / size} className="lyra-icon">
      <path className="ink" strokeLinecap="round" strokeLinejoin="round"
        d="M4.5 8.2A2.2 2.2 0 0 1 6.7 6h10.6a2.2 2.2 0 0 1 2.2 2.2v9.1a2.2 2.2 0 0 1-2.2 2.2H6.7a2.2 2.2 0 0 1-2.2-2.2z" />
      <path className="ink" strokeLinecap="round" d="M4.5 10.4h15M8.6 4.4v3.2M15.4 4.4v3.2" />
    </svg>
  );
}

export function DateField({ label, hint, ...rest }: DatePickerProps & { hint?: ReactNode }) {
  const id = useId();
  return (
    <div className="grid gap-1">
      <label htmlFor={id} className="label block text-xs font-semibold text-text-2 mb-1">
        {label}{hint && <span className="ml-2 font-normal text-text-3">{hint}</span>}
      </label>
      <DatePicker {...rest} id={id} label={typeof label === 'string' ? label : undefined} />
    </div>
  );
}
