// The card header is a profile, like Instagram and Apple Contacts: a face with a ring, the name,
// who they are in one line, data chips, a row of numbers, actions. Nothing important below the fold.
import { useNavigate } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { useState } from 'react';
import { AlertTriangle, Archive, ArchiveRestore, Download, Flag, Link2, MessageCircle, MoreHorizontal, Pencil, Play, Trash2 } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtDate, fmtRelativeDay, fmtTime } from '@/lib/format';
import type { Client } from '@/lib/types';
import { Avatar } from '@/components/ui/Avatar';
import { Button } from '@/components/ui/Button';
import { Chip } from '@/components/ui/Card';
import { Dropdown } from '@/components/ui/Misc';
import { Dialog } from '@/components/ui/Dialog';
import { Field, Textarea } from '@/components/ui/Field';
import { openConversation } from '@/lib/dock';
import { riskTone } from '../Clients';
import { AccessSection } from './ProfileTab';

function Stat({ label, value, tone }: { label: string; value: React.ReactNode; tone?: 'danger' | 'warn' }) {
  return (
    <div className="min-w-0 rounded-inner bg-panel/70 px-3 py-2.5">
      <div className="text-[11px] font-medium text-text-3">{label}</div>
      <div className={`truncate font-display text-[16px] font-bold ${tone === 'danger' ? 'text-danger' : tone === 'warn' ? 'text-warning' : ''}`}>{value}</div>
    </div>
  );
}

export function ClientHeader({ client, onEdit, onDelete }: { client: Client; onEdit: () => void; onDelete: () => void }) {
  const { t, lang } = useT();
  const nav = useNavigate();
  const qc = useQueryClient();
  const id = client.id;
  const { data: prep } = useQuery({ queryKey: keys.prep(id), queryFn: () => api.prep(id) });
  const [closing, setClosing] = useState(false);
  const [access, setAccess] = useState(false);
  const close = useMutation({
    mutationFn: (p: { note: string; plan: string }) => api.closeClient(id, p),
    onSuccess: () => { setClosing(false); qc.invalidateQueries({ queryKey: ['client', String(id)] }); qc.invalidateQueries({ queryKey: ['clients'] }); toast.success(t('client.close.done')); },
  });
  const reopen = useMutation({
    mutationFn: () => api.reopenClient(id),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['client', String(id)] }); qc.invalidateQueries({ queryKey: ['clients'] }); },
  });
  const archive = useMutation({ mutationFn: (a: boolean) => api.archiveClient(id, a), onSuccess: () => { qc.invalidateQueries({ queryKey: ['client', String(id)] }); qc.invalidateQueries({ queryKey: ['clients'] }); } });
  const newSession = useMutation({ mutationFn: () => api.createSession(id), onSuccess: (s) => nav(`/clients/${id}/sessions/${s.id}`), onError: (e) => toast.error((e as Error).message) });
  const s = client.summary;
  const ring = prep?.flag ? 'attention' : prep?.has_new ? 'new' : 'quiet';
  const who = [client.channel ? t(`channel.${client.channel}`) : '', client.started_on ? t('client.since', { date: fmtDate(client.started_on, lang, 'MMMM yyyy') }) : '', client.frequency].filter(Boolean).join(' · ');

  return (
    <section className="surface px-5 py-5 md:px-7 md:py-6" style={{ background: 'var(--hero-grad)' }}>
      <div className="flex flex-wrap items-start gap-4">
        <Avatar name={client.name} size="xl" ring={ring} />
        <div className="min-w-0 flex-1">
          <h1 className="m-0 font-display text-[28px] font-extrabold leading-tight tracking-tight">{client.name}</h1>
          {who && <div className="mt-0.5 text-[15px] text-text-2">{who}</div>}
          <div className="mt-2 flex flex-wrap gap-1.5">
            {client.status !== 'active' && <Chip tone={client.status === 'paused' ? 'warn' : 'neutral'}>{t('client.status')}: {t(`status.${client.status}`)}</Chip>}
            {client.risk_level && <Chip tone={riskTone(client.risk_level)}><AlertTriangle size={11} />{t('client.risk')}: {t(`risk.${client.risk_level}`)}</Chip>}
            {client.archived_at && <Chip tone="danger">{t('client.archived')}</Chip>}
            {client.closed_at && <Chip tone="neutral">{t('client.closedOn', { date: fmtDate(client.closed_at, lang, 'd MMM yyyy') })}</Chip>}
            {client.tags.map((tag) => <Chip key={tag} tone="active">{tag}</Chip>)}
          </div>
        </div>
        <div className="flex items-center gap-2">
          <Button variant="primary" className="shadow-[var(--shadow-cta)]" onClick={() => newSession.mutate()} loading={newSession.isPending}><Play size={16} />{t('person.newSession')}</Button>
          <Button variant="secondary" onClick={() => openConversation(id, nav)}><MessageCircle size={16} />{t('prep.write')}</Button>
          <Dropdown trigger={<Button variant="ghost" size="icon" aria-label={t('common.more')}><MoreHorizontal size={18} /></Button>} items={[
            { label: t('common.edit'), icon: <Pencil size={14} />, onSelect: onEdit },
            // The client's way in is the first thing a therapist needs after adding them, and it lived
            // under «Профіль», five sections down — Taras opened this menu looking for it (2026-09-21).
            // The same card as there, not a second implementation: a new link retires the old one, and
            // that has to be visible wherever a link can be made.
            { label: t('access.title'), icon: <Link2 size={14} />, onSelect: () => setAccess(true) },
            { label: client.archived_at ? t('client.unarchive') : t('client.archive'), icon: client.archived_at ? <ArchiveRestore size={14} /> : <Archive size={14} />, onSelect: () => archive.mutate(!client.archived_at) },
            client.closed_at
              ? { label: t('client.reopen'), icon: <Play size={14} />, onSelect: () => reopen.mutate() }
              : { label: t('client.close'), icon: <Flag size={14} />, onSelect: () => setClosing(true) },
            { label: t('client.export'), icon: <Download size={14} />, onSelect: () => { window.location.href = api.exportUrl(id); } },
            { label: t('common.delete'), icon: <Trash2 size={14} />, danger: true, onSelect: onDelete },
          ]} />
        </div>
      </div>
      <Dialog open={access} onOpenChange={setAccess} title={t('access.title')} wide>
        {access && <div className="-mx-5 -my-2"><AccessSection clientId={id} bare /></div>}
      </Dialog>
      <Dialog open={closing} onOpenChange={setClosing} title={t('client.close')} description={t('client.close.hint')}>
        <form className="grid gap-3" onSubmit={(e) => {
          e.preventDefault();
          const d = Object.fromEntries(new FormData(e.currentTarget).entries()) as Record<string, string>;
          close.mutate({ note: d.note ?? '', plan: d.plan ?? '' });
        }}>
          <Field label={t('client.close.note')}><Textarea name="note" rows={4} placeholder={t('client.close.notePlaceholder')} /></Field>
          <Field label={t('client.close.plan')}><Textarea name="plan" rows={3} placeholder={t('client.close.planPlaceholder')} /></Field>
          <Button type="submit" variant="primary" loading={close.isPending}>{t('client.close.do')}</Button>
        </form>
      </Dialog>

      <div className="mt-5 grid grid-cols-2 gap-2 sm:grid-cols-4">
        <Stat label={t('person.stat.sessions')} value={s?.sessions_count ?? 0} />
        <Stat label={t('person.stat.last')} value={s?.last_session_on ? fmtRelativeDay(s.last_session_on, lang, t) : '—'} />
        <Stat label={t('client.fact.next')} value={s?.next_appointment_at ? `${fmtRelativeDay(s.next_appointment_at, lang, t)}, ${fmtTime(s.next_appointment_at, lang)}` : t('client.fact.noNext')} />
        <Stat label={t('person.stat.mood')} value={s?.last_mood ? t(`mood.${s.last_mood}`) : '—'} tone={s?.last_mood && s.last_mood <= 2 ? 'warn' : undefined} />
      </div>
      {client.note && <p className="mt-4 mb-0 whitespace-pre-wrap text-[15px] text-text-2">{client.note}</p>}
    </section>
  );
}
