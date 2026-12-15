// Messages: an inbox of people on the left (as in messengers), the conversation on the right.
// On a phone it is either the list or the conversation. The "Reply: during working hours" line comes from settings.
import { useEffect } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { clsx } from 'clsx';
import { ArrowLeft, MessageCircle } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtRelativeDay } from '@/lib/format';
import { Avatar } from '@/components/ui/Avatar';
import { Card, EmptyState } from '@/components/ui/Card';
import { ChatThread, useLiveMessages } from '@/components/domain/Chat';

export function MessagesPage() {
  const { id } = useParams();
  const clientId = id ? Number(id) : 0;
  const { t, lang } = useT();
  const nav = useNavigate();
  const qc = useQueryClient();
  const { data: inbox = [] } = useQuery({ queryKey: keys.inbox, queryFn: api.inbox, refetchInterval: 30_000 });
  const { data: client } = useQuery({ queryKey: keys.client(clientId), queryFn: () => api.client(clientId), enabled: !!clientId });
  const { rows, merge } = useLiveMessages(clientId, (after) => api.messages(clientId, after), '/api/messages/stream', !!clientId);
  // an open conversation marks messages as read — the counters on home and in the navigation refresh
  useEffect(() => { if (clientId && rows.length) { qc.invalidateQueries({ queryKey: keys.inbox }); qc.invalidateQueries({ queryKey: keys.today }); } }, [clientId, rows.length, qc]);
  const unreadTotal = inbox.reduce((a, r) => a + r.unread, 0);

  const list = (
    <div className="flex min-h-0 flex-col">
      <div className="px-5 pt-5 pb-3 font-display text-[18px] font-bold">{t('nav.messages')}{unreadTotal ? <span className="ml-2 rounded-full bg-primary px-2 py-0.5 text-[12px] text-on-primary">{unreadTotal}</span> : null}</div>
      <div className="min-h-0 flex-1 overflow-y-auto">
        {inbox.length === 0 && <EmptyState title={t('chat.noClients')} className="py-10" />}
        {inbox.map((r) => (
          <Link key={r.client_id} to={`/messages/${r.client_id}`}
            className={clsx('flex items-center gap-3 px-5 py-3 transition-colors hover:bg-panel-2', r.client_id === clientId && 'bg-panel-2')}>
            <Avatar name={r.client_name} size="md" />
            <div className="min-w-0 flex-1">
              <div className="flex items-baseline justify-between gap-2"><span className={clsx('truncate', r.unread ? 'font-bold' : 'font-semibold')}>{r.client_name}</span>{r.last && <span className="flex-none text-[11px] text-text-3">{fmtRelativeDay(r.last.sent_at, lang, t)}</span>}</div>
              <div className={clsx('truncate text-[13px]', r.unread ? 'font-medium text-text' : 'text-text-3')}>{r.last ? `${r.last.sender === 'therapist' ? `${t('chat.you')}: ` : ''}${r.last.body}` : t('chat.noMessages')}</div>
            </div>
            {r.unread > 0 && <span className="flex h-5 min-w-5 items-center justify-center rounded-full bg-primary px-1.5 text-[11px] font-bold text-on-primary">{r.unread}</span>}
          </Link>
        ))}
      </div>
    </div>
  );

  return (
    <Card className="grid h-[calc(100dvh-180px)] min-h-[480px] overflow-hidden md:h-[calc(100dvh-140px)] md:grid-cols-[320px_1fr]">
      <div className={clsx('min-h-0 border-line md:border-r', clientId && 'hidden md:flex md:flex-col')}>{list}</div>
      <div className={clsx('min-h-0', !clientId && 'hidden md:block')}>
        {clientId && client ? (
          <ChatThread rows={rows} me="therapist" docked empty={t('chat.empty')} className="h-full"
            onSend={async (b) => { const m = await api.sendMessage(clientId, b); merge([m]); qc.invalidateQueries({ queryKey: keys.inbox }); }}
            header={
              <div className="flex flex-none items-center gap-3 border-b border-line px-4 py-3">
                <button type="button" className="md:hidden rounded-full p-1.5 text-text-2 hover:bg-panel-3" onClick={() => nav('/messages')} aria-label={t('common.back')}><ArrowLeft size={18} /></button>
                <Avatar name={client.name} size="md" />
                <div className="min-w-0 flex-1"><Link to={`/clients/${clientId}`} className="block truncate font-semibold hover:text-primary">{client.name}</Link></div>
              </div>
            } />
        ) : (
          <div className="flex h-full flex-col items-center justify-center gap-2 text-text-3"><MessageCircle size={32} /><div className="text-[14px]">{t('chat.pick')}</div></div>
        )}
      </div>
    </Card>
  );
}
