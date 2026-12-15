// The week/day grid: twenty-four hours tall, scrollable, with appointments that can be dragged to another
// hour or another day, stretched by the lower edge, and drawn straight on the empty grid.
// The therapist comes here from Google Calendar, so the gestures have to be the ones their hands know.
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { format, isSameDay } from 'date-fns';
import { uk as ukLocale, enGB } from 'date-fns/locale';
import { clsx } from 'clsx';
import type { Appointment } from '@/lib/types';
import { inZone } from '@/lib/tz';
import { useT } from '@/lib/i18n';

const HOUR = 56;        // one hour in pixels
const SNAP = 15;        // minutes — the step the grid snaps a dragged appointment to
const GUTTER = 56;      // the hour column on the left; mirrors .cal-grid in index.css
const MIN_MIN = 15;     // the shortest appointment the grid allows
const MAX_MIN = 600;    // the longest one the backend accepts (AppointmentController)
const HOLD_MS = 220;    // a finger has to rest on an appointment this long before it starts to move

type Kind = 'move' | 'resize' | 'resize-top' | 'create';

type Drag = {
  kind: Kind;
  id: number | null;
  day: number;      // index in `days`
  start: number;    // minutes from midnight
  dur: number;
  grab: number;     // minutes between the appointment start and the point the pointer took hold of
  anchor: number;   // where a "draw a new appointment" gesture started
  x0: number; y0: number;
  live: boolean;    // the gesture passed the threshold; until then it is still a tap or a scroll
  touch: boolean;
  pointerId: number;
};

export type Placed = { a: Appointment; start: number; dur: number; day: number; col: number; cols: number };

const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v));
const hhmm = (m: number) => `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`;

/** Side by side instead of on top of each other: overlapping appointments share the width of the day. */
function place(items: Omit<Placed, 'col' | 'cols'>[]): Placed[] {
  const sorted = [...items].sort((x, y) => x.start - y.start || y.dur - x.dur);
  const out: Placed[] = [];
  let cluster: Placed[] = [];
  let clusterEnd = -1;
  const flush = () => {
    const cols = cluster.reduce((m, p) => Math.max(m, p.col + 1), 0);
    cluster.forEach((p) => { p.cols = cols; });
    out.push(...cluster);
    cluster = [];
    clusterEnd = -1;
  };
  for (const it of sorted) {
    if (it.start >= clusterEnd && cluster.length) flush();
    const taken = cluster.filter((p) => p.start + p.dur > it.start).map((p) => p.col);
    let col = 0;
    while (taken.includes(col)) col += 1;
    cluster.push({ ...it, col, cols: 1 });
    clusterEnd = Math.max(clusterEnd, it.start + it.dur);
  }
  if (cluster.length) flush();
  return out;
}

export function CalendarGrid({ days, appts, workStart, workEnd, showDays = true, onOpen, onCreate, onMove }: {
  days: Date[];
  showDays?: boolean;
  appts: Appointment[];
  workStart: number;
  workEnd: number;
  onOpen: (a: Appointment) => void;
  onCreate: (at: Date, durationMin: number) => void;
  onMove: (a: Appointment, at: Date, durationMin: number) => void;
}) {
  const { t, lang } = useT();
  const locale = lang === 'uk' ? ukLocale : enGB;
  const scrollRef = useRef<HTMLDivElement>(null);
  const bodyRef = useRef<HTMLDivElement>(null);
  const holdRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const lastRef = useRef({ x: 0, y: 0 });
  const dragRef = useRef<Drag | null>(null);
  const [drag, setDragState] = useState<Drag | null>(null);
  const setDrag = (d: Drag | null) => { dragRef.current = d; setDragState(d); };
  const today = inZone(new Date());
  const [now, setNow] = useState(() => today.getHours() * 60 + today.getMinutes());

  // The working day is where the therapist lives: the grid opens there instead of at midnight — and
  // it opens on as much of it as fits. Half an hour of slack above `work_start` cost the last hour of
  // the day: with 09:00–19:00 in a 648px viewport the 19:00 appointment was below the fold on the
  // first paint, which is the one hour somebody checking their evening is looking for.
  useLayoutEffect(() => {
    const el = scrollRef.current;
    if (!el) return;
    // both of these measure from the top of the *scroller*, and the sticky weekday header sits above
    // the hour body inside it — sixty-nine pixels that the first version of this clamp forgot, which
    // is exactly enough to leave the last working hour below the fold
    const head = bodyRef.current?.offsetTop ?? 0;
    const wanted = Math.max(0, head + (workStart - 0.5) * HOUR);
    // down to the end of the last thing actually in the week, not to a fixed hour past `work_end`.
    // An hour of slack fits a fifty-minute session starting at 19:00 and cuts a ninety-minute one in
    // half — the grid should open on what is there, and what is there is known here.
    const latest = appts.reduce((m, a) => {
      const e = inZone(new Date(a.ends_at));
      return Math.max(m, e.getHours() + e.getMinutes() / 60);
    }, workEnd + 1);
    const last = Math.max(0, head + Math.min(24, latest) * HOUR - el.clientHeight);
    el.scrollTop = Math.min(wanted, last);
  }, [workStart, workEnd, appts]);

  useEffect(() => {
    const tick = () => { const d = inZone(new Date()); setNow(d.getHours() * 60 + d.getMinutes()); };
    const id = setInterval(tick, 60_000);
    return () => clearInterval(id);
  }, []);

  const placed = useMemo(() => {
    const byDay = days.map((d, i) => appts
      .filter((a) => isSameDay(inZone(new Date(a.starts_at)), d))
      .map((a) => {
        const s = inZone(new Date(a.starts_at));
        const e = inZone(new Date(a.ends_at));
        return { a, day: i, start: s.getHours() * 60 + s.getMinutes(), dur: Math.max(MIN_MIN, Math.round((e.getTime() - s.getTime()) / 60000)) };
      }));
    return byDay.flatMap((items) => place(items));
  }, [appts, days]);

  const geo = () => {
    const r = bodyRef.current!.getBoundingClientRect();
    return { top: r.top, left: r.left + GUTTER, colW: (r.width - GUTTER) / days.length };
  };
  const minuteAt = (clientY: number, top: number) => ((clientY - top) / HOUR) * 60;

  function begin(e: React.PointerEvent, d: Omit<Drag, 'x0' | 'y0' | 'live' | 'touch' | 'pointerId'>) {
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
    const touch = e.pointerType === 'touch';
    lastRef.current = { x: e.clientX, y: e.clientY };
    setDrag({ ...d, x0: e.clientX, y0: e.clientY, live: false, touch, pointerId: e.pointerId });
    if (touch && d.kind !== 'create') {
      holdRef.current = setTimeout(() => {
        const cur = dragRef.current;
        if (cur) { setDrag({ ...cur, live: true }); navigator.vibrate?.(8); }
      }, HOLD_MS);
    }
  }

  function onPointerMove(e: React.PointerEvent) {
    const d = dragRef.current;
    if (!d || d.pointerId !== e.pointerId) return;
    const dy = e.clientY - lastRef.current.y;
    lastRef.current = { x: e.clientX, y: e.clientY };
    if (!d.live) {
      const far = Math.abs(e.clientX - d.x0) > 6 || Math.abs(e.clientY - d.y0) > 6;
      if (!far) return;
      if (d.touch) {
        if (holdRef.current) { clearTimeout(holdRef.current); holdRef.current = null; }
        // the finger left before the hold fired, so the gesture is a scroll. On the empty grid the browser
        // already scrolls it (touch-action: pan-y); on a block we own the gesture and scroll the grid ourselves
        if (d.kind === 'create') { setDrag(null); return; }
        if (scrollRef.current) scrollRef.current.scrollTop -= dy;
        return;
      }
      setDrag({ ...d, live: true });
    }
    const cur = dragRef.current!;
    const g = geo();
    const box = scrollRef.current?.getBoundingClientRect();
    if (box && scrollRef.current) {
      // dragging past the edge pulls the grid along, otherwise an 8:00 session can never reach 21:00
      if (e.clientY < box.top + 48) scrollRef.current.scrollTop -= 10;
      else if (e.clientY > box.bottom - 48) scrollRef.current.scrollTop += 10;
    }
    const min = minuteAt(e.clientY, g.top);
    if (cur.kind === 'resize') {
      setDrag({ ...cur, dur: clamp(Math.round((min - cur.start) / SNAP) * SNAP, MIN_MIN, Math.min(MAX_MIN, 1440 - cur.start)) });
      return;
    }
    if (cur.kind === 'resize-top') {
      // the lower edge stays where it is (it lives in `anchor`), the start moves under the pointer
      const end = cur.anchor;
      const start = clamp(Math.round(min / SNAP) * SNAP, Math.max(0, end - MAX_MIN), end - MIN_MIN);
      setDrag({ ...cur, start, dur: end - start });
      return;
    }
    if (cur.kind === 'create') {
      const edge = clamp(Math.round(min / SNAP) * SNAP, 0, 1440);
      const start = Math.min(cur.anchor, edge);
      setDrag({ ...cur, start, dur: Math.max(SNAP, Math.abs(edge - cur.anchor)) });
      return;
    }
    const start = clamp(Math.round((min - cur.grab) / SNAP) * SNAP, 0, 1440 - cur.dur);
    const day = clamp(Math.floor((e.clientX - g.left) / g.colW), 0, days.length - 1);
    setDrag({ ...cur, start, day });
  }

  function onPointerUp(e: React.PointerEvent) {
    const d = dragRef.current;
    if (!d || d.pointerId !== e.pointerId) return;
    if (holdRef.current) { clearTimeout(holdRef.current); holdRef.current = null; }
    setDrag(null);
    const at = new Date(days[d.day]);
    at.setMinutes(d.start);
    if (!d.live) {
      if (d.kind === 'create') onCreate(at, 0);
      else { const a = appts.find((x) => x.id === d.id); if (a) onOpen(a); }
      return;
    }
    if (d.kind === 'create') { onCreate(at, d.dur); return; }
    const a = appts.find((x) => x.id === d.id);
    if (a) onMove(a, at, d.dur);
  }

  const cancel = () => {
    if (holdRef.current) { clearTimeout(holdRef.current); holdRef.current = null; }
    setDrag(null);
  };

  const hours = Array.from({ length: 24 }, (_, i) => i);
  const ghost = drag?.live ? drag : null;
  const dragged = ghost && ghost.kind !== 'create' ? ghost.id : null;

  return (
    <div ref={scrollRef} className="relative max-h-[min(72vh,760px)] overflow-y-auto overscroll-contain">
      {showDays && (
      <div className="cal-grid sticky top-0 z-20 border-b border-line bg-panel" style={{ ['--days' as string]: days.length }}>
        <div />
        {days.map((d) => {
          const isToday = isSameDay(d, today);
          return (
            <div key={d.toISOString()} className="px-1 py-2 text-center">
              <div className={clsx('text-xs font-semibold', isToday ? 'text-primary' : 'text-text-3')}>{format(d, 'EEE', { locale })}</div>
              <div className={clsx('mx-auto mt-1 flex h-8 w-8 items-center justify-center rounded-full font-display text-[15px] font-bold',
                isToday ? 'bg-primary text-on-primary' : 'text-text')}>{format(d, 'd')}</div>
            </div>
          );
        })}
      </div>
      )}
      <div ref={bodyRef} className="cal-grid relative" style={{ ['--days' as string]: days.length, height: 24 * HOUR }}>
        <div className="relative">
          {hours.map((h) => (
            <div key={h} className="absolute right-2 text-[11px] tabular-nums text-text-3" style={{ top: h * HOUR - 6 }}>{h > 0 ? `${String(h).padStart(2, '0')}:00` : ''}</div>
          ))}
        </div>
        {days.map((d, di) => {
          const isToday = isSameDay(d, today);
          return (
            <div key={d.toISOString()} className="relative border-l border-line" style={{ touchAction: 'pan-y' }}
              onPointerDown={(e) => {
                if (e.button !== 0 && e.pointerType === 'mouse') return;
                const g = geo();
                const anchor = clamp(Math.floor(minuteAt(e.clientY, g.top) / 30) * 30, 0, 1440 - 30);
                begin(e, { kind: 'create', id: null, day: di, start: anchor, dur: 30, grab: 0, anchor });
              }}
              onPointerMove={onPointerMove} onPointerUp={onPointerUp} onPointerCancel={cancel}>
              {/* the hours outside the working day stay visible but step back */}
              <div className="pointer-events-none absolute inset-x-0 top-0 bg-panel-2/70" style={{ height: workStart * HOUR }} />
              <div className="pointer-events-none absolute inset-x-0 bg-panel-2/70" style={{ top: workEnd * HOUR, bottom: 0 }} />
              {hours.map((h) => <div key={h} className="pointer-events-none absolute inset-x-0 border-t border-line/70" style={{ top: h * HOUR }} />)}
              {placed.filter((p) => p.day === di).map((p) => {
                const a = p.a;
                // resizing stretches the block in place; moving lifts a copy and leaves the slot empty
                const g = ghost && (ghost.kind === 'resize' || ghost.kind === 'resize-top') && ghost.id === a.id ? ghost : null;
                const start = g ? g.start : p.start;
                const dur = g ? g.dur : p.dur;
                const hidden = ghost?.kind === 'move' && ghost.id === a.id;
                const off = p.cols > 1 ? { left: `calc(${(p.col / p.cols) * 100}% + 2px)`, width: `calc(${100 / p.cols}% - 4px)` } : { left: 4, right: 4 };
                const tone = a.status === 'cancelled' || a.status === 'no_show'
                  ? 'bg-panel-3 text-text-3 line-through'
                  : a.status === 'held' ? 'bg-success-soft text-success' : 'bg-primary-soft text-primary';
                return (
                  <div key={a.id} role="button" tabIndex={0} aria-label={`${a.client_name} ${hhmm(start)}`}
                    onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); onOpen(a); } }}
                    onPointerDown={(e) => {
                      e.stopPropagation();
                      if (e.button !== 0 && e.pointerType === 'mouse') return;
                      const gg = geo();
                      begin(e, { kind: 'move', id: a.id, day: di, start: p.start, dur: p.dur, grab: minuteAt(e.clientY, gg.top) - p.start, anchor: p.start });
                    }}
                    onPointerMove={onPointerMove} onPointerUp={onPointerUp} onPointerCancel={cancel}
                    className={clsx('group absolute select-none overflow-hidden rounded-xl px-2 py-1 text-left text-xs font-semibold shadow-sm ring-1 ring-inset ring-current/15 transition-[filter,box-shadow] hover:brightness-95 focus-visible:outline focus-visible:outline-2 focus-visible:outline-primary',
                      tone, dragged === a.id && 'z-30 shadow-[var(--shadow-2)] brightness-100', hidden && 'opacity-0')}
                    style={{ top: start / 60 * HOUR, height: Math.max(20, dur / 60 * HOUR - 2), touchAction: 'none', ...off }}>
                    <div className="truncate">{a.client_name}</div>
                    {dur >= 40 && <div className="truncate font-normal opacity-80">{hhmm(start)}{a.kind ? ` · ${t(`cal.kind.${a.kind}`)}` : ''}</div>}
                    {/* both edges drag: the upper one moves the start and leaves the end alone,
                        the lower one changes the length. On a very short block they would eat the
                        whole card and moving it would become impossible, so they stay away. */}
                    {p.dur >= 30 && (['resize-top', 'resize'] as const).map((kind) => (
                      <div key={kind}
                        className={clsx('absolute inset-x-0 h-2.5 cursor-ns-resize opacity-0 transition-opacity group-hover:opacity-100 group-focus-within:opacity-100',
                          kind === 'resize-top' ? 'top-0' : 'bottom-0')}
                        onPointerDown={(e) => {
                          e.stopPropagation();
                          if (e.button !== 0 && e.pointerType === 'mouse') return;
                          const gg = geo();
                          begin(e, {
                            kind, id: a.id, day: di, start: p.start, dur: p.dur,
                            grab: minuteAt(e.clientY, gg.top) - p.start,
                            anchor: kind === 'resize-top' ? p.start + p.dur : p.start,
                          });
                        }}
                        onPointerMove={onPointerMove} onPointerUp={onPointerUp} onPointerCancel={cancel}>
                        <div className="mx-auto h-1 w-8 rounded-full bg-current opacity-60" />
                      </div>
                    ))}
                  </div>
                );
              })}
              {ghost && ghost.kind === 'create' && ghost.day === di && (
                <div className="pointer-events-none absolute inset-x-1 rounded-xl border border-dashed border-primary bg-primary-soft px-2 py-1 text-xs font-semibold text-primary"
                  style={{ top: ghost.start / 60 * HOUR, height: Math.max(20, ghost.dur / 60 * HOUR - 2) }}>
                  {hhmm(ghost.start)}–{hhmm(ghost.start + ghost.dur)}
                </div>
              )}
              {ghost && ghost.kind === 'move' && ghost.day === di && dragged !== null && (
                <div className="pointer-events-none absolute inset-x-1 rounded-xl bg-primary px-2 py-1 text-xs font-semibold text-on-primary shadow-[var(--shadow-2)]"
                  style={{ top: ghost.start / 60 * HOUR, height: Math.max(20, ghost.dur / 60 * HOUR - 2) }}>
                  <div className="truncate">{appts.find((x) => x.id === ghost.id)?.client_name}</div>
                  <div className="font-normal opacity-90">{hhmm(ghost.start)}–{hhmm(ghost.start + ghost.dur)}</div>
                </div>
              )}
              {isToday && (
                <div className="pointer-events-none absolute inset-x-0 z-10 flex items-center" style={{ top: now / 60 * HOUR }}>
                  <div className="h-2 w-2 -translate-x-1/2 rounded-full bg-danger" />
                  <div className="h-px flex-1 bg-danger" />
                </div>
              )}
            </div>
          );
        })}
      </div>
    </div>
  );
}
