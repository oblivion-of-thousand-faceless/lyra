// The month: six weeks of cells with the appointments as chips. A different job from the week grid —
// there the vertical axis is time, here a cell is a whole day — so it is a separate component rather
// than a mode of the other one. Dragging a chip to another day keeps the hour and the length.
import { useMemo, useRef, useState } from 'react';
import { addDays, format, isSameDay, isSameMonth, startOfMonth, startOfWeek } from 'date-fns';
import { uk as ukLocale, enGB } from 'date-fns/locale';
import { clsx } from 'clsx';
import type { Appointment } from '@/lib/types';
import { inZone } from '@/lib/tz';
import { useT } from '@/lib/i18n';

const SHOWN = 3;   // chips per cell before "+N"

const hhmm = (d: Date) => `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;

export function CalendarMonth({ anchor, appts, workStart, workEnd, defaultMin, onOpen, onCreate, onMove, onPickDay }: {
  anchor: Date;
  appts: Appointment[];
  workStart: number;
  workEnd: number;
  defaultMin: number;
  onOpen: (a: Appointment) => void;
  onCreate: (at: Date, durationMin: number) => void;
  onMove: (a: Appointment, at: Date, durationMin: number) => void;
  onPickDay: (day: Date) => void;
}) {
  const { t, lang } = useT();
  const locale = lang === 'uk' ? ukLocale : enGB;
  const today = inZone(new Date());
  const [more, setMore] = useState<Date | null>(null);
  const drag = useRef<{ id: number; from: number; x0: number; y0: number; live: boolean; pointerId: number } | null>(null);
  const [over, setOver] = useState(-1);

  const days = useMemo(() => {
    const first = startOfWeek(startOfMonth(anchor), { weekStartsOn: 1 });
    return Array.from({ length: 42 }, (_, i) => addDays(first, i));
  }, [anchor]);

  const byDay = useMemo(() => {
    const map = new Map<string, Appointment[]>();
    for (const a of appts) {
      const key = format(inZone(new Date(a.starts_at)), 'yyyy-MM-dd');
      (map.get(key) ?? map.set(key, []).get(key)!).push(a);
    }
    for (const list of map.values()) list.sort((x, y) => x.starts_at.localeCompare(y.starts_at));
    return map;
  }, [appts]);
  const ofDay = (d: Date) => byDay.get(format(d, 'yyyy-MM-dd')) ?? [];

  /** A click on an empty day offers the first hour of the working day that is still free. */
  const freeHour = (d: Date) => {
    const busy = new Set(ofDay(d).map((a) => inZone(new Date(a.starts_at)).getHours()));
    for (let h = workStart; h < workEnd; h += 1) if (!busy.has(h)) return h;
    return workStart;
  };

  const startDrag = (e: React.PointerEvent, a: Appointment, from: number) => {
    if (e.button !== 0 && e.pointerType === 'mouse') return;
    e.stopPropagation();
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
    drag.current = { id: a.id, from, x0: e.clientX, y0: e.clientY, live: false, pointerId: e.pointerId };
  };
  const moveDrag = (e: React.PointerEvent) => {
    const d = drag.current;
    if (!d || d.pointerId !== e.pointerId) return;
    if (!d.live && Math.abs(e.clientX - d.x0) < 6 && Math.abs(e.clientY - d.y0) < 6) return;
    d.live = true;
    // a month cell is a box, not a timeline: the day under the pointer is simply the cell it is over
    const cell = (document.elementFromPoint(e.clientX, e.clientY) as HTMLElement | null)?.closest('[data-day]');
    setOver(cell ? Number(cell.getAttribute('data-day')) : -1);
  };
  const endDrag = (e: React.PointerEvent, a: Appointment) => {
    const d = drag.current;
    drag.current = null;
    const target = over;
    setOver(-1);
    if (!d || d.pointerId !== e.pointerId) return;
    if (!d.live) { onOpen(a); return; }
    if (target < 0 || target === d.from) return;
    const s = inZone(new Date(a.starts_at));
    const at = new Date(days[target]);
    at.setHours(s.getHours(), s.getMinutes(), 0, 0);
    onMove(a, at, Math.round((+new Date(a.ends_at) - +new Date(a.starts_at)) / 60000));
  };

  return (
    <>
      <div className="grid grid-cols-7 border-b border-line">
        {days.slice(0, 7).map((d) => (
          <div key={d.toISOString()} className="px-2 py-2 text-center text-xs font-semibold text-text-3">{format(d, 'EEE', { locale })}</div>
        ))}
      </div>
      <div className="grid grid-cols-7">
        {days.map((d, i) => {
          const list = ofDay(d);
          const outside = !isSameMonth(d, anchor);
          const isToday = isSameDay(d, today);
          return (
            <div key={d.toISOString()} data-day={i}
              onPointerMove={moveDrag}
              onClick={() => onCreate(new Date(d.getFullYear(), d.getMonth(), d.getDate(), freeHour(d), 0), defaultMin)}
              className={clsx('min-h-[64px] cursor-pointer border-b border-l border-line p-1.5 transition-colors first:border-l-0 hover:bg-panel-2 sm:min-h-[104px]',
                outside && 'bg-panel-2/40', over === i && 'bg-primary-soft')}>
              <button type="button" onClick={(e) => { e.stopPropagation(); onPickDay(d); }}
                className={clsx('mb-1 flex h-6 min-w-6 items-center justify-center rounded-full px-1.5 font-display text-[13px] font-bold tabular-nums transition-colors',
                  isToday ? 'bg-primary text-on-primary' : outside ? 'text-text-3' : 'text-text hover:bg-panel-3')}>
                {format(d, 'd')}
              </button>
              {/* a phone column is about fifty pixels wide — there a day says "how many", not "who" */}
              <div className="flex flex-wrap gap-1 sm:hidden">
                {list.slice(0, 4).map((a) => (
                  <span key={a.id} className={clsx('h-1.5 w-1.5 rounded-full',
                    a.status === 'cancelled' || a.status === 'no_show' ? 'bg-line-strong' : a.status === 'held' ? 'bg-success' : 'bg-primary')} />
                ))}
              </div>
              <div className="hidden gap-1 sm:grid">
                {list.slice(0, SHOWN).map((a) => {
                  const s = inZone(new Date(a.starts_at));
                  const tone = a.status === 'cancelled' || a.status === 'no_show'
                    ? 'bg-panel-3 text-text-3 line-through'
                    : a.status === 'held' ? 'bg-success-soft text-success' : 'bg-primary-soft text-primary';
                  return (
                    <div key={a.id} role="button" tabIndex={0} aria-label={`${a.client_name} ${hhmm(s)}`}
                      onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); onOpen(a); } }}
                      onPointerDown={(e) => startDrag(e, a, i)}
                      onPointerMove={moveDrag}
                      onPointerUp={(e) => { e.stopPropagation(); endDrag(e, a); }}
                      onPointerCancel={() => { drag.current = null; setOver(-1); }}
                      onClick={(e) => e.stopPropagation()}
                      className={clsx('flex min-w-0 select-none items-baseline gap-1 rounded-lg px-1.5 py-1 text-left text-[12px] font-semibold transition-[filter] hover:brightness-95 focus-visible:outline focus-visible:outline-2 focus-visible:outline-primary', tone)}
                      style={{ touchAction: 'none' }}>
                      <span className="flex-none tabular-nums opacity-80">{hhmm(s)}</span>
                      <span className="min-w-0 truncate">{a.client_name}</span>
                    </div>
                  );
                })}
                {list.length > SHOWN && (
                  <button type="button" onClick={(e) => { e.stopPropagation(); setMore(d); }}
                    className="rounded-lg px-1.5 py-0.5 text-left text-[12px] font-semibold text-text-3 hover:bg-panel-3">
                    {t('cal.more', { count: list.length - SHOWN })}
                  </button>
                )}
              </div>
            </div>
          );
        })}
      </div>

      {more && (
        <div className="fixed inset-0 z-40 flex items-center justify-center bg-[var(--backdrop)] fade-in" onClick={() => setMore(null)}>
          <div className="w-[min(360px,calc(100%-32px))] rounded-[20px] bg-panel p-4 shadow-lg pop-in" onClick={(e) => e.stopPropagation()}>
            <div className="mb-3 font-display text-[16px] font-bold">{format(more, 'd MMMM', { locale })}</div>
            <div className="grid gap-1.5">
              {ofDay(more).map((a) => (
                <button key={a.id} onClick={() => { setMore(null); onOpen(a); }}
                  className="flex items-baseline gap-2 rounded-xl bg-panel-2 px-3 py-2 text-left text-[14px] hover:bg-panel-3">
                  <span className="flex-none font-semibold tabular-nums">{hhmm(inZone(new Date(a.starts_at)))}</span>
                  <span className="min-w-0 truncate">{a.client_name}</span>
                </button>
              ))}
            </div>
          </div>
        </div>
      )}
    </>
  );
}
