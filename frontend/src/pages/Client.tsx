// The client card: the profile on top (face, numbers, actions) and five tabs of content.
// Old links to the fourteen tabs now land on the section where the same thing lives.
import { useState } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { AlertTriangle } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { Skeleton } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { Tabs, TabPanel } from '@/components/ui/Tabs';
import { Dialog } from '@/components/ui/Dialog';
import { ClientFormDialog } from '@/components/domain/ClientForm';
import { ClientHeader } from './client/ClientHeader';
import { OverviewTab } from './client/OverviewTab';
import { SessionsTab } from './client/SessionsTab';
import { BetweenTab } from './client/BetweenTab';
import { MeasuresTab } from './client/MeasuresTab';
import { ProfileTab } from './client/ProfileTab';

const TABS = ['overview', 'sessions', 'between', 'measures', 'profile'];
const MOVED: Record<string, string> = {
  notes: 'between', homework: 'between', goals: 'between', habits: 'between', journal: 'between', methods: 'between', apps: 'between',
  intake: 'profile', access: 'profile', billing: 'profile', audit: 'profile', documents: 'profile', safety: 'profile', consents: 'profile', contact: 'profile',
};

export function ClientPage() {
  const { id: idParam } = useParams();
  const id = Number(idParam);
  const { t } = useT();
  const nav = useNavigate();
  const qc = useQueryClient();
  const [params, setParams] = useSearchParams();
  const asked = params.get('tab') ?? '';
  const tab = TABS.includes(asked) ? asked : MOVED[asked] ?? 'overview';
  const anchor = MOVED[asked] ? asked : '';
  const setTab = (v: string) => setParams(v === 'overview' ? {} : { tab: v }, { replace: true });
  const [editing, setEditing] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);

  const { data: client, isLoading } = useQuery({ queryKey: keys.client(id), queryFn: () => api.client(id) });
  const { data: sessions = [] } = useQuery({ queryKey: keys.sessions(id), queryFn: () => api.sessions(id) });
  const { data: homework = [] } = useQuery({ queryKey: keys.homework(id), queryFn: () => api.homework(id) });
  const { data: goals = [] } = useQuery({ queryKey: keys.goals(id), queryFn: () => api.goals(id) });
  const { data: measures = [] } = useQuery({ queryKey: keys.measures(id), queryFn: () => api.measures(id) });
  const { data: checkins = [] } = useQuery({ queryKey: keys.checkins(id), queryFn: () => api.checkins(id) });
  const { data: notes = [] } = useQuery({ queryKey: keys.notes({ client_id: id }), queryFn: () => api.notes({ client_id: id }) });
  const { data: habits = [] } = useQuery({ queryKey: keys.habits(id), queryFn: () => api.habits(id) });
  const { data: journal = [] } = useQuery({ queryKey: keys.journal(id), queryFn: () => api.journal(id) });
  const { data: safety } = useQuery({ queryKey: keys.safety(id), queryFn: () => api.safetyPlan(id) });

  const remove = useMutation({ mutationFn: () => api.deleteClient(id), onSuccess: () => { qc.invalidateQueries({ queryKey: ['clients'] }); nav('/clients'); } });
  const newSession = useMutation({ mutationFn: () => api.createSession(id), onSuccess: (s) => nav(`/clients/${id}/sessions/${s.id}`), onError: (e) => toast.error((e as Error).message) });

  if (isLoading || !client) return <div className="grid gap-3"><Skeleton className="h-40 rounded-card" /><Skeleton className="h-64 rounded-card" /></div>;
  const openHw = homework.filter((h) => !h.done_at);

  return (
    <div className="grid gap-5">
      <ClientHeader client={client} onEdit={() => setEditing(true)} onDelete={() => setConfirmDelete(true)} />
      <Tabs value={tab} onValueChange={setTab} items={[
        { value: 'overview', label: t('tab.overview') },
        { value: 'sessions', label: t('tab.sessions'), badge: sessions.length },
        { value: 'between', label: <><span className="sm:hidden">{t('tab.betweenShort')}</span><span className="hidden sm:inline">{t('tab.between')}</span></>, badge: openHw.length || undefined },
        { value: 'measures', label: t('tab.measures'), badge: client.summary?.pending_measures },
        { value: 'profile', label: <span className="inline-flex items-center gap-1">{t('tab.profile')}{client.risk_level === 'high' && safety && !safety.filled && <AlertTriangle size={12} className="text-danger" />}</span> },
      ]}>
        <TabPanel value="overview"><OverviewTab clientId={id} client={client} sessions={sessions} homework={homework} goals={goals} measures={measures} checkins={checkins} notes={notes} habits={habits} journal={journal} safety={safety} /></TabPanel>
        <TabPanel value="sessions"><SessionsTab clientId={id} sessions={sessions} onNew={() => newSession.mutate()} /></TabPanel>
        <TabPanel value="between"><BetweenTab clientId={id} notes={notes} habits={habits} journal={journal} anchor={anchor} /></TabPanel>
        <TabPanel value="measures"><MeasuresTab clientId={id} measures={measures} /></TabPanel>
        <TabPanel value="profile"><ProfileTab clientId={id} client={client} anchor={anchor} onEdit={() => setEditing(true)} /></TabPanel>
      </Tabs>
      <ClientFormDialog open={editing} onOpenChange={setEditing} client={client} />
      <Dialog open={confirmDelete} onOpenChange={setConfirmDelete} title={t('client.deleteTitle')} description={t('client.deleteHint')}>
        <div className="flex justify-end gap-2"><Button onClick={() => setConfirmDelete(false)}>{t('common.cancel')}</Button><Button variant="danger" onClick={() => remove.mutate()} loading={remove.isPending}>{t('common.delete')}</Button></div>
      </Dialog>
    </div>
  );
}
