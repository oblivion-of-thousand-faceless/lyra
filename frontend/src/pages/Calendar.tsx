// Calendar: week (desktop) / day (phone), appointments, recurring series, "create a session".
// The grid itself lives in CalendarGrid — dragging, resizing and drawing a new appointment happen there.
import { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { addDays, addMonths, addWeeks, format, isSameDay, startOfMonth, startOfWeek, setHours, setMinutes } from 'date-fns';
import { clsx } from 'clsx';
import { ChevronLeft, ChevronRight, Plus } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtDate, fmtTime } from '@/lib/format';
import { dayStart, fromZone, inZone, useZone } from '@/lib/tz';
import type { Appointment, Client } from '@/lib/types';
import { Card, Chip } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { Dialog } from '@/components/ui/Dialog';
import { Field, Input, Select, Textarea } from '@/components/ui/Field';
import { PageHeader, Segmented } from '@/components/ui/Misc';
import { CalendarGrid } from '@/components/domain/CalendarGrid';
import { CalendarMonth } from '@/components/domain/CalendarMonth';

export function CalendarPage() {
  const { t, lang } = useT();
  const nav = useNavigate();
  const qc = useQueryClient();
  useZone();   // the grid is drawn by the clock: when the therapist's zone arrives, it has to be redrawn
  // the grid thinks in the therapist's wall-clock time: otherwise, from Madrid, an appointment is
  // labelled "14:00" but drawn in the 13:00 row, and midnight ones slide to the neighbouring day
  const [anchor, setAnchor] = useState(() => dayStart());
  // the chosen view outlives the visit: a therapist who lives in the month should not pick it every morning
  const [view, setView] = useState<'week' | 'day' | 'month'>(() => {
    const kept = localStorage.getItem('lyra.calView');
    if (kept === 'week' || kept === 'day' || kept === 'month') return kept;
    return window.innerWidth < 720 ? 'day' : 'week';
  });
  useEffect(() => { try { localStorage.setItem('lyra.calView', view); } catch { /* private mode */ } }, [view]);
  const [creating, setCreating] = useState<{ at: Date; min?: number } | null>(null);
  // "Create -> Appointment" from any screen: we open the form on the next full hour
  const [params, setParams] = useSearchParams();
  useEffect(() => {
    if (params.get('new') !== '1') return;
    setCreating({ at: setMinutes(setHours(dayStart(), inZone(new Date()).getHours() + 1), 0) });
    setParams({}, { replace: true });
  }, [params, setParams]);
  const [selected, setSelected] = useState<Appointment | null>(null);
  const { data: settings } = useQuery({ queryKey: keys.settings, queryFn: api.settings });
  const days = useMemo(() => {
    if (view === 'month') {
      // the month is drawn as six full weeks, so the query window has to cover them all
      const first = startOfWeek(startOfMonth(anchor), { weekStartsOn: 1 });
      return Array.from({ length: 42 }, (_, i) => addDays(first, i));
    }
    const start = view === 'week' ? startOfWeek(anchor, { weekStartsOn: 1 }) : anchor;
    return Array.from({ length: view === 'week' ? 7 : 1 }, (_, i) => addDays(start, i));
  }, [anchor, view]);
  // the query window is the therapist's day: the browser's midnight would clip the edge appointments
  const from = fromZone(`${format(days[0], 'yyyy-MM-dd')}T00:00`);
  const to = fromZone(`${format(addDays(days[days.length - 1], 1), 'yyyy-MM-dd')}T00:00`);
  const { data: appts = [] } = useQuery({ queryKey: keys.appointments(from, to), queryFn: () => api.appointments(from, to) });
  // in the day view the strip needs the whole week: a day with nothing on it should look different
  const weekDays = useMemo(() => Array.from({ length: 7 }, (_, i) => addDays(startOfWeek(anchor, { weekStartsOn: 1 }), i)), [anchor]);
  const weekFrom = fromZone(`${format(weekDays[0], 'yyyy-MM-dd')}T00:00`);
  const weekTo = fromZone(`${format(addDays(weekDays[6], 1), 'yyyy-MM-dd')}T00:00`);
  const { data: weekAppts = [] } = useQuery({
    queryKey: keys.appointments(weekFrom, weekTo), queryFn: () => api.appointments(weekFrom, weekTo), enabled: view === 'day',
  });
  const { data: clients = [] } = useQuery({ queryKey: keys.clients({ summary: false }), queryFn: () => api.clients({ summary: false }) });
  const invalidate = () => { qc.invalidateQueries({ queryKey: ['appointments'] }); qc.invalidateQueries({ queryKey: ['today'] }); };
  const create = useMutation({ mutationFn: (p: Record<string, unknown>) => api.createAppointment(p), onSuccess: () => { invalidate(); setCreating(null); }, onError: (e) => toast.error((e as Error).message) });
  const patch = useMutation({
    mutationFn: ({ id, p }: { id: number; p: Record<string, unknown> }) => api.patchAppointment(id, p),
    onSuccess: (a) => { invalidate(); setSelected((cur) => (cur && cur.id === a.id ? a : cur)); },
    onError: (e) => { invalidate(); toast.error((e as Error).message); },
  });
  const remove = useMutation({ mutationFn: ({ id, scope }: { id: number; scope: 'one' | 'series' }) => api.deleteAppointment(id, scope), onSuccess: () => { invalidate(); setSelected(null); } });
  // Dragging must feel like paper: the block stays where it was dropped while the request flies, and the
  // toast keeps the way back. Taking it back is written into the cache too — otherwise a refetch still in
  // flight from the move can land after the undo and put the block back where nobody asked for it.
  // requests go out one after another: a move and the undo that follows it a second later must reach
  // the server in that order, or the appointment ends up wherever the slower request landed
  const queue = useRef<Promise<unknown>>(Promise.resolve());
  const write = (id: number, starts: string, durationMin: number) => {
    const ends = new Date(+new Date(starts) + durationMin * 60000).toISOString();
    for (const key of [keys.appointments(from, to), keys.appointments(weekFrom, weekTo)]) {
      qc.setQueryData(key, (rows: Appointment[] | undefined) => rows?.map((r) => (r.id === id ? { ...r, starts_at: starts, ends_at: ends } : r)));
    }
    queue.current = queue.current
      .then(() => patch.mutateAsync({ id, p: { starts_at: starts, duration_min: durationMin } }))
      .catch(() => { /* the mutation already told the therapist and refetched */ });
  };
  const move = (a: Appointment, at: Date, durationMin: number) => {
    const starts = fromZone(format(at, "yyyy-MM-dd'T'HH:mm"));
    const wasMin = Math.round((+new Date(a.ends_at) - +new Date(a.starts_at)) / 60000);
    if (starts === a.starts_at && durationMin === wasMin) return;
    write(a.id, starts, durationMin);
    // the same eight seconds the check-in gives back for one number: this one moved a real hour in a
    // real diary and had two and a half, the shortest way back in the product
    toast.success(`${a.client_name} · ${fmtDate(starts, lang, 'd MMM')}, ${fmtTime(starts, lang)}`, {
      duration: 8000,
      action: { label: t('common.undo'), onClick: () => write(a.id, a.starts_at, wasMin) },
    });
  };
  const toSession = useMutation({ mutationFn: (id: number) => api.appointmentToSession(id), onSuccess: (r, id) => { const a = appts.find((x) => x.id === id); nav(`/clients/${a?.client_id}/sessions/${r.session_id}`); } });

  const startH = Number((settings?.work_start ?? '08:00').slice(0, 2));
  const endH = Math.max(startH + 1, Number((settings?.work_end ?? '20:00').slice(0, 2)));
  const shift = (n: number) => setAnchor((d) => (view === 'month' ? addMonths(d, n) : view === 'week' ? addWeeks(d, n) : addDays(d, n)));

  return (
    <div>
      <PageHeader title={t('cal.title')}
        sub={view === 'month' ? fmtDate(anchor.toISOString(), lang, 'LLLL yyyy')
          : view === 'week' ? `${fmtDate(days[0].toISOString(), lang, 'd MMM')} – ${fmtDate(days[6].toISOString(), lang, 'd MMM yyyy')}`
          : fmtDate(anchor.toISOString(), lang, 'EEEE, d MMMM yyyy')}
        action={<>
          {/* the phone keeps the switcher (a month at a glance is worth the row) but not a second
              create button — the round one already makes an appointment */}
          <span className="flex"><Segmented label={t('nav.calendar')} value={view} onChange={setView} options={[{ value: 'month', label: t('cal.month') }, { value: 'week', label: t('cal.week') }, { value: 'day', label: t('cal.day') }]} /></span>
          {/* one group, so a wrap never leaves «›» alone on a line below its own «‹» */}
          <span className="flex flex-none items-center gap-1">
            <Button variant="ghost" size="icon" onClick={() => shift(-1)} aria-label={t('cal.prev')}><ChevronLeft size={18} /></Button>
            <Button variant="secondary" size="sm" onClick={() => setAnchor(dayStart())}>{t('common.today')}</Button>
            <Button variant="ghost" size="icon" onClick={() => shift(1)} aria-label={t('cal.next')}><ChevronRight size={18} /></Button>
          </span>
          <span className="hidden sm:flex"><Button variant="primary" onClick={() => setCreating({ at: setMinutes(setHours(anchor, Math.max(startH, inZone(new Date()).getHours() + 1)), 0) })}><Plus size={16} />{t('cal.new')}</Button></span>
        </>} />
      {view === 'day' && (
        // one day fills the screen on a phone, so the week lives in a strip above it — jumping to Thursday
        // must not cost three taps on the arrow
        <div className="mb-3 grid grid-cols-7 gap-1">
          {weekDays.map((d) => {
            const on = isSameDay(d, anchor);
            const busy = weekAppts.some((a) => isSameDay(inZone(new Date(a.starts_at)), d));
            return (
              <button key={d.toISOString()} onClick={() => setAnchor(d)}
                className={clsx('rounded-2xl py-2 text-center transition-colors', on ? 'bg-cta text-cta-ink' : 'bg-panel text-text-2 hover:bg-panel-2')}>
                <div className="text-[11px] font-medium opacity-80">{fmtDate(d.toISOString(), lang, 'EEEEEE')}</div>
                <div className="font-display text-[17px] font-bold">{format(d, 'd')}</div>
                <div className={clsx('mx-auto mt-0.5 h-1 w-1 rounded-full', busy ? (on ? 'bg-cta-ink' : 'bg-primary') : 'bg-transparent')} />
              </button>
            );
          })}
        </div>
      )}
      <Card className="overflow-hidden p-0">
        {view === 'month' ? (
          <CalendarMonth anchor={anchor} appts={appts} workStart={startH} workEnd={endH}
            defaultMin={settings?.default_session_min ?? 50}
            onOpen={setSelected}
            onCreate={(at, min) => setCreating({ at, min: min || undefined })}
            onMove={move}
            onPickDay={(d) => { setAnchor(d); setView('day'); }} />
        ) : (
          <CalendarGrid days={days} appts={appts} workStart={startH} workEnd={endH} showDays={days.length > 1}
            onOpen={setSelected}
            onCreate={(at, min) => setCreating({ at, min: min || undefined })}
            onMove={move} />
        )}
      </Card>

      <Dialog open={!!creating} onOpenChange={(o) => !o && setCreating(null)} title={t('cal.new')}>
        {creating && <AppointmentForm at={creating.at} clients={clients} busy={create.isPending} defaultMin={creating.min ?? settings?.default_session_min ?? 50}
          onSubmit={(p) => create.mutate(p)} />}
      </Dialog>

      <Dialog open={!!selected} onOpenChange={(o) => !o && setSelected(null)} title={selected?.client_name ?? ''} description={selected ? `${fmtDate(selected.starts_at, lang, 'EEEE, d MMM')} · ${fmtTime(selected.starts_at, lang)}–${fmtTime(selected.ends_at, lang)}` : undefined}>
        {selected && (
          <div className="grid gap-3">
            <div className="flex flex-wrap gap-2">{(['planned', 'held', 'cancelled', 'no_show'] as const).map((s) => <Chip key={s} tone={selected.status === s ? 'active' : 'neutral'} onClick={() => patch.mutate({ id: selected.id, p: { status: s } })}>{t(`cal.status.${s}`)}</Chip>)}</div>
            {selected.location && <div className="text-sm text-text-2">{selected.location}</div>}
            {selected.note && <div className="text-sm">{selected.note}</div>}
            {selected.reminder_sent_at && <div className="text-xs text-text-3">{t('cal.reminderSent')}</div>}
            <div className="flex flex-wrap gap-2">
              <Button variant="primary" onClick={() => toSession.mutate(selected.id)}>{t('cal.toSession')}</Button>
              <Button variant="ghost" onClick={() => nav(`/clients/${selected.client_id}`)}>{t('client.title')}</Button>
              <Button variant="danger" size="sm" onClick={() => remove.mutate({ id: selected.id, scope: 'one' })}>{t('cal.deleteOne')}</Button>
              {selected.series_id && <Button variant="danger" size="sm" onClick={() => remove.mutate({ id: selected.id, scope: 'series' })}>{t('cal.deleteSeries')}</Button>}
            </div>
          </div>
        )}
      </Dialog>
    </div>
  );
}

function AppointmentForm({ at, clients, busy, onSubmit, defaultMin, clientId }: { at: Date; clients: Client[]; busy: boolean; onSubmit: (p: Record<string, unknown>) => void; defaultMin: number; clientId?: number }) {
  const { t } = useT();
  const local = format(at, "yyyy-MM-dd'T'HH:mm");
  return (
    <form className="grid gap-3" onSubmit={(e) => { e.preventDefault(); const d = Object.fromEntries(new FormData(e.currentTarget).entries()) as Record<string, string>;
      onSubmit({ client_id: Number(d.client_id), starts_at: fromZone(d.starts_at), duration_min: Number(d.duration_min), kind: d.kind, location: d.location, note: d.note, repeat_weeks: Number(d.repeat_weeks || 0) }); }}>
      <Field label={t('cal.client')}><Select name="client_id" required defaultValue={clientId ?? ''}><option value="" disabled>—</option>{clients.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}</Select></Field>
      <div className="grid grid-cols-2 gap-3">
        <Field label={t('cal.starts')}><Input name="starts_at" type="datetime-local" defaultValue={local} required /></Field>
        <Field label={t('cal.duration')}><Input name="duration_min" type="number" min={5} max={600} defaultValue={defaultMin} /></Field>
        <Field label={t('cal.kind')}><Select name="kind" defaultValue="online">{['', 'online', 'in_person'].map((k) => <option key={k} value={k}>{t(`cal.kind.${k}`)}</option>)}</Select></Field>
        <Field label={t('cal.repeat')}><div className="flex items-center gap-2"><Input name="repeat_weeks" type="number" min={0} max={52} defaultValue={0} className="w-24" /><span className="text-xs text-text-3">{t('cal.repeatTimes')}</span></div></Field>
      </div>
      <Field label={t('cal.location')}><Input name="location" /></Field>
      <Field label={t('cal.note')}><Textarea name="note" rows={2} /></Field>
      <Button type="submit" variant="primary" loading={busy}>{t('common.create')}</Button>
    </form>
  );
}
