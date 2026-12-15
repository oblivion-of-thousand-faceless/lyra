// A look at one person: like a profile in the products billions use — the face, a row of numbers,
// the actions right beneath them, and only then the content. Nothing important below the fold.
import { Link, useNavigate } from 'react-router-dom';
import { useMutation, useQuery } from '@tanstack/react-query';
import { toast } from 'sonner';
import { ArrowRight, MessageCircle, Play } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtRelativeDay, fmtTime } from '@/lib/format';
import type { ClientPrepData } from '@/lib/types';
import { Avatar } from '@/components/ui/Avatar';
import { Button } from '@/components/ui/Button';
import { Sheet } from '@/components/ui/Sheet';
import { openConversation } from '@/lib/dock';
import { PrepColumns } from './Hero';

export type PersonStatus = { ring: 'attention' | 'new' | 'quiet'; word: string };

function Stat({ label, value, tone }: { label: string; value: React.ReactNode; tone?: 'danger' | 'warn' }) {
  return (
    <div className="min-w-0 rounded-[14px] bg-panel-2 px-3 py-2.5">
      <div className="text-[11px] font-medium text-text-3">{label}</div>
      <div className={`truncate font-display text-[15px] font-bold ${tone === 'danger' ? 'text-danger' : tone === 'warn' ? 'text-warning' : ''}`}>{value}</div>
    </div>
  );
}

export function PersonSheet({ person, status, onClose }:
  { person: ClientPrepData | null; status: (p: ClientPrepData) => PersonStatus; onClose: () => void }) {
  const { t, lang } = useT();
  const nav = useNavigate();
  const id = person?.client_id ?? 0;
  const { data: client } = useQuery({ queryKey: keys.client(id), queryFn: () => api.client(id), enabled: !!person });
  const start = useMutation({
    mutationFn: () => api.createSession(id),
    onSuccess: (s) => { onClose(); nav(`/clients/${id}/sessions/${s.id}`); },
    onError: (e) => toast.error((e as Error).message),
  });
  if (!person) return null;
  const s = status(person);
  const since = person.since_last_session, before = person.before_session;
  const quiet = !person.reasons.length && !since.homework.length && !since.journal.some((j) => j.text.trim())
    && !since.checkins.count && !before.last_plan && !before.memos.length && !before.measures.length && !before.homework_overdue.length;
  const next = person.next_appointment_at
    ? `${t('home.people.next')}: ${fmtRelativeDay(person.next_appointment_at, lang, t)}, ${fmtTime(person.next_appointment_at, lang)}`
    : t('home.people.noNext');
  const sum = client?.summary;

  return (
    <Sheet open onOpenChange={(o) => !o && onClose()} title={person.name} description={s.word ? t(s.word) : undefined}
      header={
        <div className="px-6 pb-5 pt-7" style={{ background: 'var(--hero-grad)' }}>
          <div className="flex items-center gap-4">
            <Avatar name={person.name} size="xl" ring={s.ring} />
            <div className="min-w-0">
              <div className="font-display text-[22px] font-extrabold leading-tight">{person.name}</div>
              <div className="mt-0.5 flex flex-wrap items-center gap-x-2 text-[14px] text-text-2">
                {s.word && <span className={`font-semibold ${s.ring === 'attention' ? 'text-danger' : s.ring === 'new' ? 'text-primary' : 'text-text-2'}`}>{t(s.word)}</span>}
                {s.word && <span className="text-text-3">·</span>}
                <span>{next}</span>
              </div>
            </div>
          </div>
          <div className="mt-5 grid grid-cols-4 gap-2">
            <Stat label={t('person.stat.sessions')} value={sum?.sessions_count ?? '—'} />
            <Stat label={t('person.stat.last')} value={sum?.last_session_on ? fmtRelativeDay(sum.last_session_on, lang, t) : '—'} />
            <Stat label={t('person.stat.mood')} value={sum?.last_mood ? t(`mood.${sum.last_mood}`) : '—'} tone={sum?.last_mood && sum.last_mood <= 2 ? 'warn' : undefined} />
            <Stat label={t('person.stat.risk')} value={client?.risk_level ? t(`risk.${client.risk_level}`) : '—'} tone={client?.risk_level === 'high' ? 'danger' : client?.risk_level === 'medium' ? 'warn' : undefined} />
          </div>
          <div className="mt-4 flex flex-wrap gap-2">
            <Button variant="primary" className="shadow-[var(--shadow-cta)]" onClick={() => start.mutate()} loading={start.isPending}><Play size={16} />{t('person.newSession')}</Button>
            <Link to={`/clients/${person.client_id}`} onClick={onClose}><Button variant="secondary">{t('person.card')}<ArrowRight size={16} /></Button></Link>
            <Button variant="secondary" onClick={() => { onClose(); openConversation(person.client_id, nav); }}><MessageCircle size={16} />{t('prep.write')}</Button>
          </div>
        </div>
      }>
      <div className="px-6 py-5">
        {quiet
          ? <div className="rounded-[14px] bg-panel-2 px-4 py-6 text-center text-text-2">{t('home.people.quietLong')}</div>
          : <PrepColumns prep={person} stacked cards />}
      </div>
    </Sheet>
  );
}
