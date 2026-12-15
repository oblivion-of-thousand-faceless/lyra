// Home: a greeting and three numbers, the next appointment with its prep, the day's timeline,
// people with status rings, professional news and notes not tied to a client. One focal point — the hero;
// no create buttons in the header: you create a client where the clients are.
import { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { SessionChanges, SessionRequests } from '@/components/home/SessionRequests';
import { ArrowRight, FileWarning, Sparkles } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { useAuth } from '@/lib/auth';
import { fmtDate } from '@/lib/format';
import { inZone } from '@/lib/tz';
import { offline } from '@/lib/offline';
import type { PendingNote } from '@/lib/types';
import { Skeleton, Stat } from '@/components/ui/Card';
import { Sheet } from '@/components/ui/Sheet';
import { Avatar } from '@/components/ui/Avatar';
import { Button } from '@/components/ui/Button';
import { ClientFormDialog } from '@/components/domain/ClientForm';
import { Hero } from '@/components/home/Hero';
import { DayTimeline } from '@/components/home/DayTimeline';
import { PeopleRow } from '@/components/home/PeopleRow';
import { NewsCards } from '@/components/home/NewsCards';
import { InboxNotes } from '@/components/home/InboxNotes';
import { Todo } from '@/components/home/Todo';

export function HomePage() {
  const { t, lang } = useT();
  const { me } = useAuth();
  const qc = useQueryClient();
  const { data, isLoading } = useQuery({ queryKey: keys.today, queryFn: api.today });
  const { data: feed } = useQuery({ queryKey: keys.feed, queryFn: api.feed });
  const [pending, setPending] = useState<PendingNote[]>([]);
  const [newClient, setNewClient] = useState(false);
  const [missingOpen, setMissingOpen] = useState(false);
  const nav = useNavigate();
  const [now, setNow] = useState(() => new Date());

  useEffect(() => {
    offline.pending().then(setPending);
    offline.flush().then((n) => { if (n) qc.invalidateQueries({ queryKey: ['notes'] }); });
    return offline.subscribe(setPending);
  }, [qc]);
  useEffect(() => { const id = window.setInterval(() => setNow(new Date()), 60_000); return () => window.clearInterval(id); }, []);

  const seed = useMutation({
    mutationFn: () => api.demoSeed(lang),
    onSuccess: () => { qc.invalidateQueries(); toast.success(t('common.done')); },
    onError: (e) => toast.error((e as Error).message),
  });

  const hour = inZone(now).getHours();
  const greeting = hour < 12 ? t('today.greeting.morning') : hour < 18 ? t('today.greeting.day') : t('today.greeting.evening');
  const firstName = me?.name ? me.name.split(' ')[0] : '';
  const empty = !!data && data.active_clients === 0 && data.unfiled_count === 0;
  const next = data?.next_appointment ?? null;
  const nextRow = next ? data?.appointments.find((r) => r.appointment.id === next.appointment_id) : undefined;
  const allPast = !!data && data.appointments.length > 0 && data.appointments.every((r) => new Date(r.appointment.ends_at).getTime() <= now.getTime());

  return (
    <div className="grid gap-6 md:gap-8">
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="m-0 font-display text-[30px] font-extrabold leading-tight tracking-tight">{greeting}{firstName ? `, ${firstName}` : ''}</h1>
          <div className="mt-1 text-[15px] text-text-2">{fmtDate(data?.date ?? now.toISOString(), lang, 'EEEE, d MMMM')}</div>
        </div>
        {data && !empty && (
          <div className="grid w-full grid-cols-3 gap-3 sm:w-auto sm:min-w-[360px]">
            <Stat label={t('home.tile.today')} value={data.appointments.length} onClick={() => document.getElementById('day')?.scrollIntoView({ behavior: 'smooth', block: 'start' })} />
            <Stat label={t('home.tile.clients')} value={data.active_clients} onClick={() => nav('/clients')} />
            <Stat label={t('home.tile.notesMissing')} value={data.notes_missing.total} tone={data.notes_missing.total ? 'warn' : undefined}
              onClick={data.notes_missing.total ? () => setMissingOpen(true) : undefined} />
          </div>
        )}
      </header>

      {isLoading && <Skeleton className="h-52 rounded-card" />}

      {empty && (
        <section className="surface rounded-card px-6 py-10 text-center md:px-8" style={{ background: 'var(--hero-grad)' }}>
          <Sparkles className="mx-auto mb-3 text-primary" size={28} />
          <div className="font-display text-[26px] font-extrabold leading-tight">{t('home.empty.title')}</div>
          <div className="mx-auto mt-2 max-w-md text-text-2">{t('home.empty.hint')}</div>
          <div className="mt-6 flex flex-wrap justify-center gap-3">
            <Button variant="primary" size="lg" className="shadow-[var(--shadow-cta)]" onClick={() => setNewClient(true)}>{t('home.empty.add')}</Button>
            <Button variant="ghost" size="lg" onClick={() => seed.mutate()} loading={seed.isPending}>{t('today.loadDemo')}</Button>
          </div>
        </section>
      )}

      {data && !empty && (
        <>
          <Hero next={next} endsAt={nextRow?.appointment.ends_at ?? null} emptyDay={data.appointments.length === 0 && !allPast} />
          {/* someone is waiting for an answer about their own time: that comes before the news */}
          <SessionRequests rows={data.session_requests ?? []} />
          <SessionChanges rows={data.session_changes ?? []} total={data.session_changes_total} />
          <div id="day" className="scroll-mt-24"><DayTimeline rows={data.appointments} missing={data.notes_missing} now={now} /></div>
          {feed && feed.clients.length > 0 && <PeopleRow people={feed.clients} />}
          <div className="grid items-start gap-6 lg:grid-cols-[1.4fr_1fr] md:gap-8">
            <NewsCards news={feed?.news ?? []} />
            <div className="grid gap-6 md:gap-8">
              <Todo />
              <InboxNotes notes={data.unfiled} pending={pending} />
            </div>
          </div>
        </>
      )}

      <ClientFormDialog open={newClient} onOpenChange={setNewClient} />

      {/* sessions with no note — a centred list that leads straight into the session */}
      <Sheet open={missingOpen} onOpenChange={setMissingOpen} title={t('home.notesMissingTitle')}
        header={
          <div className="px-6 pb-5 pt-7" style={{ background: 'var(--hero-grad)' }}>
            <div className="font-display text-[22px] font-extrabold leading-tight">{t('home.notesMissingTitle')}</div>
          </div>
        }>
        <div className="divide-y divide-line">
          {data?.notes_missing.items.map((s) => (
            <Link key={s.session_id} to={`/clients/${s.client_id}/sessions/${s.session_id}`} onClick={() => setMissingOpen(false)}
              className="group flex items-center gap-3 px-6 py-3.5 transition-colors hover:bg-panel-2">
              <Avatar name={s.client_name} size="md" />
              <div className="min-w-0 flex-1">
                <div className="truncate font-semibold">{s.client_name}</div>
                <div className="text-[13px] text-text-3">{fmtDate(s.held_on, lang, 'd MMMM')} · {t('today.ageDays', { count: s.age_days })}</div>
              </div>
              <FileWarning size={16} className="text-warning" />
              <span className="flex items-center gap-1 text-[13px] font-semibold text-primary opacity-0 transition-opacity group-hover:opacity-100">{t('home.notesMissingOpen')}<ArrowRight size={14} /></span>
            </Link>
          ))}
          {data && data.notes_missing.total > data.notes_missing.items.length && (
            <div className="px-6 py-3 text-[13px] text-text-3">{t('feed.more', { count: data.notes_missing.total - data.notes_missing.items.length })}</div>
          )}
        </div>
      </Sheet>
    </div>
  );
}
