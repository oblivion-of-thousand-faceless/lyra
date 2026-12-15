// Clients: people as profile cards, not table rows. Every card is a face with a status ring,
// who they are, and four labelled facts. The filters are visible pills, not select boxes.
import { useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Plus, Search, Users } from 'lucide-react';
import { clsx } from 'clsx';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtDate, fmtRelativeDay, fmtTime, hue } from '@/lib/format';
import { measureLabel } from '@/lib/measures';
import type { Client } from '@/lib/types';
import { Chip, EmptyState, Skeleton } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/Field';
import { Avatar } from '@/components/ui/Avatar';
import { ClientFormDialog } from '@/components/domain/ClientForm';

let searchDraft = '';   // the search text survives navigation between screens

export function riskTone(r: string): 'danger' | 'warn' | 'neutral' | undefined {
  return r === 'high' ? 'danger' : r === 'medium' ? 'warn' : r === 'low' ? 'neutral' : undefined;
}

function Fact({ label, value, tone }: { label: string; value: React.ReactNode; tone?: 'warn' | 'danger' }) {
  return (
    <div className="min-w-0">
      <div className="text-[11px] font-medium text-text-3">{label}</div>
      <div className={clsx('truncate text-[13px] font-semibold', tone === 'danger' ? 'text-danger' : tone === 'warn' ? 'text-warning' : 'text-text')}>{value}</div>
    </div>
  );
}

export function ClientCard({ c }: { c: Client }) {
  const { t, lang } = useT();
  const s = c.summary;
  const h = hue(c.name);
  const ring = c.risk_level === 'high' ? 'attention' : 'quiet';
  const measure = s?.last_measure && s.last_measure_score !== null
    ? measureLabel(t, { instrument: s.last_measure, score: s.last_measure_score, band: s.last_measure_band ?? '', filled_at: '' }) : null;
  return (
    <Link to={`/clients/${c.id}`}
      className="surface group flex flex-col overflow-hidden transition hover:-translate-y-0.5 hover:shadow-[var(--shadow-2)]">
      {/* the person's colour stripe: lightness from the theme, hue from the name; no text runs over it */}
      <div className="h-12" style={{ background: `linear-gradient(135deg, hsl(${h} 55% var(--band-l1)), hsl(${(h + 40) % 360} 55% var(--band-l2)))` }} />
      <div className="-mt-7 flex flex-col gap-3 px-5 pb-5">
        <div className="flex items-end gap-3">
          <Avatar name={c.name} size="xl" ring={ring} className="border-4 border-panel" />
          <div className="min-w-0 flex-1 pt-8">
            <div className="truncate font-display text-[17px] font-bold leading-tight group-hover:text-primary">{c.name}</div>
            <div className="truncate text-[12px] text-text-3">
              {c.channel ? t(`channel.${c.channel}`) : ''}{c.channel && c.started_on ? ' · ' : ''}{c.started_on ? t('client.since', { date: fmtDate(c.started_on, lang, 'MMMM yyyy') }) : ''}
            </div>
          </div>
        </div>
        {(c.status !== 'active' || c.risk_level || c.tags.length > 0) && (
          <div className="flex flex-wrap gap-1.5">
            {c.status !== 'active' && <Chip tone={c.status === 'paused' ? 'warn' : 'neutral'}>{t('client.status')}: {t(`status.${c.status}`)}</Chip>}
            {c.risk_level && <Chip tone={riskTone(c.risk_level)}>{t('client.risk')}: {t(`risk.${c.risk_level}`)}</Chip>}
            {c.tags.map((tag) => <Chip key={tag} tone="active">{tag}</Chip>)}
          </div>
        )}
        <div className="grid grid-cols-2 gap-x-3 gap-y-2 rounded-inner bg-panel-2 px-3.5 py-3">
          <Fact label={t('client.fact.last')} value={s?.last_session_on ? fmtRelativeDay(s.last_session_on, lang, t) : '—'} />
          <Fact label={t('client.fact.next')} value={s?.next_appointment_at ? `${fmtRelativeDay(s.next_appointment_at, lang, t)}, ${fmtTime(s.next_appointment_at, lang)}` : t('client.fact.noNext')} />
          <Fact label={t('client.fact.sessions')} value={s?.sessions_count ?? 0} />
          <Fact label={t('client.fact.mood')} value={s?.last_mood ? t(`mood.${s.last_mood}`) : '—'} tone={s?.last_mood && s.last_mood <= 2 ? 'warn' : undefined} />
          {s && s.open_homework > 0 && <Fact label={t('client.fact.homework')} value={t('client.fact.open', { count: s.open_homework })} />}
          {measure && <div className="col-span-2"><Fact label={t('client.fact.measure')} value={measure} tone={['severe', 'moderately_severe', 'high'].includes(s?.last_measure_band ?? '') ? 'danger' : undefined} /></div>}
        </div>
      </div>
    </Link>
  );
}

const STATUSES = ['', 'active', 'paused', 'finished'] as const;

export function ClientsPage() {
  const { t } = useT();
  const nav = useNavigate();
  const [q, setQ] = useState(searchDraft);
  const [status, setStatus] = useState<string>('active');
  const [tag, setTag] = useState('');
  const [archived, setArchived] = useState(false);
  const [creating, setCreating] = useState(false);
  const { data, isLoading } = useQuery({ queryKey: keys.clients({ archived }), queryFn: () => api.clients({ archived }) });
  const { data: tags = [] } = useQuery({ queryKey: keys.tags, queryFn: api.clientTags });
  const rows = useMemo(() => {
    const n = q.trim().toLowerCase();
    return (data ?? []).filter((c) => (!n || `${c.name} ${c.note} ${c.tags.join(' ')}`.toLowerCase().includes(n)) && (!status || c.status === status) && (!tag || c.tags.includes(tag)));
  }, [data, q, status, tag]);
  const pill = (active: boolean) => clsx('flex-none whitespace-nowrap rounded-full px-3.5 py-1.5 text-[13px] font-semibold transition-colors', active ? 'bg-cta text-cta-ink' : 'bg-panel text-text-2 hover:bg-panel-2 border border-line');

  return (
    <div className="grid gap-6">
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="m-0 font-display text-[30px] font-extrabold leading-tight tracking-tight">{t('client.title')}</h1>
          {/* what is on the screen, not what exists: the page opened saying nine over five cards,
              because the filter defaults to «Активні» and the number counted everything */}
          {data && <div className="mt-1 text-[15px] text-text-2">{t('client.count', { n: rows.length })}</div>}
        </div>
        <Button variant="primary" size="lg" className="shadow-[var(--shadow-cta)]" onClick={() => setCreating(true)}><Plus size={18} />{t('client.add')}</Button>
      </header>

      <div className="flex min-w-0 flex-wrap items-center gap-2">
        <div className="relative w-full min-w-0 sm:w-72">
          <Search size={16} className="pointer-events-none absolute left-3.5 top-3 text-text-3" />
          <Input type="search" value={q} onChange={(e) => { setQ(e.target.value); searchDraft = e.target.value; }} placeholder={t('client.search')} className="rounded-full pl-10" />
        </div>
        <div className="flex max-w-full flex-wrap gap-1.5">
          {STATUSES.map((s) => (
            <button key={s} type="button" onClick={() => { setStatus(s); setArchived(false); }} className={pill(status === s && !archived)}>
              {s ? t(`client.filter.${s}`) : t('common.all')}
            </button>
          ))}
          <button type="button" onClick={() => { setArchived(true); setStatus(''); }} className={pill(archived)}>{t('client.filter.archived')}</button>
        </div>
      </div>
      {/* tags on their own row under the statuses: on a laptop they did not fit alongside and overlapped (Taras, 2026-09-16) */}
      {tags.length > 0 && (
        <div className="-mt-3 scroll-x no-scrollbar flex w-full min-w-0 gap-1.5 sm:flex-wrap sm:overflow-visible">
          {tags.map((x) => <button key={x} type="button" onClick={() => setTag(tag === x ? '' : x)} className={pill(tag === x)}>#{x}</button>)}
        </div>
      )}

      {isLoading ? (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">{[0, 1, 2].map((i) => <Skeleton key={i} className="h-56 rounded-card" />)}</div>
      ) : rows.length ? (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">{rows.map((c) => <ClientCard key={c.id} c={c} />)}</div>
      ) : (
        <div className="surface rounded-card" style={{ background: 'var(--hero-grad)' }}>
          <EmptyState icon={<Users />} title={data?.length ? t('client.noMatch') : t('client.none')}
            action={!data?.length && <Button variant="primary" onClick={() => setCreating(true)}><Plus size={16} />{t('client.add')}</Button>} />
        </div>
      )}
      <ClientFormDialog open={creating} onOpenChange={setCreating} onSaved={(c) => nav(`/clients/${c.id}`)} />
    </div>
  );
}
