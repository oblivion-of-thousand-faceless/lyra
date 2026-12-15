// Conversations within reach: collapsed, the dock is a round button at the bottom left (mirroring "Create");
// expanded, it is a floating window inset from the edges that closes on a click outside it
// or on Esc. Nothing is glued to the bottom and nothing overlaps the page (Taras, 2026-09-17).
import { useEffect, useRef } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { clsx } from 'clsx';
import { ArrowLeft, Maximize2, MessageCircle, X } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { useAuth } from '@/lib/auth';
import { dock, useDock } from '@/lib/dock';
import { fmtRelativeDay } from '@/lib/format';
import { Avatar } from '@/components/ui/Avatar';
import { ChatThread, useLiveMessages } from '@/components/domain/Chat';

export function MessagesDock() {
  const { t, lang } = useT();
  const { me } = useAuth();
  const loc = useLocation();
  const qc = useQueryClient();
  const { open, clientId } = useDock();
  const box = useRef<HTMLDivElement>(null);
  const onMessagesPage = loc.pathname.startsWith('/messages');
  const enabled = !!me && !onMessagesPage;
  const { data: inbox = [] } = useQuery({ queryKey: keys.inbox, queryFn: api.inbox, enabled, refetchInterval: 45_000 });
  const { data: client } = useQuery({ queryKey: keys.client(clientId), queryFn: () => api.client(clientId), enabled: enabled && open && !!clientId });
  const { rows, merge } = useLiveMessages(clientId, (after) => api.messages(clientId, after), '/api/messages/stream', enabled && open && !!clientId);
  const unread = inbox.reduce((a, r) => a + r.unread, 0);

  useEffect(() => {
    if (enabled && open && clientId && rows.length) { qc.invalidateQueries({ queryKey: keys.inbox }); qc.invalidateQueries({ queryKey: keys.today }); }
  }, [enabled, open, clientId, rows.length, qc]);

  // the window behaves like a menu: a click outside it or Esc collapses it back into the button
  useEffect(() => {
    if (!open || !enabled) return;
    const away = (e: MouseEvent) => { if (box.current && !box.current.contains(e.target as Node)) dock.set({ open: false }); };
    const esc = (e: KeyboardEvent) => { if (e.key === 'Escape') dock.set({ open: false }); };
    // pointerdown in the capture phase: otherwise a click on a page card manages to fire twice
    window.addEventListener('pointerdown', away, true);
    window.addEventListener('keydown', esc);
    return () => { window.removeEventListener('pointerdown', away, true); window.removeEventListener('keydown', esc); };
  }, [open, enabled]);

  if (!enabled) return null;

  if (!open) {
    return (
      <button type="button" data-app-dock onClick={() => dock.set({ open: true })} aria-label={t('nav.messages')} title={t('nav.messages')}
        className="fixed bottom-8 left-[max(1rem,calc(50vw-590px-4.5rem))] z-30 hidden h-[52px] w-[52px] items-center justify-center rounded-full border border-line bg-panel text-text-2 shadow-[var(--shadow-2)] transition hover:-translate-y-0.5 hover:text-text md:flex">
        <MessageCircle size={22} />
        {unread > 0 && <span className="absolute -right-1 -top-1 flex h-5 min-w-5 items-center justify-center rounded-full bg-primary px-1.5 text-[11px] font-bold text-on-primary">{unread}</span>}
      </button>
    );
  }

  return (
    <div data-app-dock ref={box} className="fixed bottom-8 left-[max(1rem,calc(50vw-590px-4.5rem))] z-30 hidden w-[min(380px,calc(100vw-64px))] md:block">
      <div className="flex h-[min(520px,calc(100dvh-140px))] flex-col overflow-hidden rounded-[20px] border border-line bg-panel shadow-[var(--shadow-2)] pop-in">
        <div className="flex flex-none items-center gap-2 border-b border-line px-4 py-3">
          {clientId ? (
            <>
              <button type="button" onClick={() => dock.set({ clientId: 0 })} aria-label={t('common.back')} className="rounded-full p-1.5 text-text-2 hover:bg-panel-3"><ArrowLeft size={16} /></button>
              {client && <Avatar name={client.name} size="sm" />}
              {client && <Link to={`/clients/${clientId}`} className="min-w-0 flex-1 truncate font-display text-[15px] font-bold hover:text-primary">{client.name}</Link>}
            </>
          ) : (
            <>
              <MessageCircle size={18} className="text-text-2" />
              <span className="font-display text-[15px] font-bold">{t('nav.messages')}</span>
              {unread > 0 && <span className="flex h-5 min-w-5 items-center justify-center rounded-full bg-primary px-1.5 text-[11px] font-bold text-on-primary">{unread}</span>}
            </>
          )}
          <span className="ml-auto flex flex-none items-center gap-1">
            <Link to="/messages" aria-label={t('chat.openAll')} className="rounded-full p-1.5 text-text-3 hover:bg-panel-3 hover:text-text-2"><Maximize2 size={15} /></Link>
            <button type="button" onClick={() => dock.set({ open: false })} aria-label={t('common.close')} className="rounded-full p-1.5 text-text-3 hover:bg-panel-3 hover:text-text-2"><X size={16} /></button>
          </span>
        </div>

        {clientId && client ? (
          <ChatThread rows={rows} me="therapist" docked empty={t('chat.empty')} className="min-h-0 flex-1"
            onSend={async (b) => { const m = await api.sendMessage(clientId, b); merge([m]); qc.invalidateQueries({ queryKey: keys.inbox }); }} />
        ) : (
          <div className="min-h-0 flex-1 overflow-y-auto">
            {inbox.length === 0 && <div className="px-4 py-8 text-center text-[13px] text-text-3">{t('chat.noClients')}</div>}
            {inbox.map((r) => (
              <button key={r.client_id} type="button" onClick={() => dock.set({ clientId: r.client_id })}
                className="flex w-full items-center gap-2.5 px-4 py-2.5 text-left transition-colors hover:bg-panel-2">
                <Avatar name={r.client_name} size="sm" />
                <span className="min-w-0 flex-1">
                  <span className="flex items-baseline justify-between gap-2">
                    <span className={clsx('truncate text-[14px]', r.unread ? 'font-bold' : 'font-semibold')}>{r.client_name}</span>
                    {r.last && <span className="flex-none text-[11px] text-text-3">{fmtRelativeDay(r.last.sent_at, lang, t)}</span>}
                  </span>
                  <span className={clsx('block truncate text-[12px]', r.unread ? 'font-medium text-text' : 'text-text-3')}>
                    {r.last ? `${r.last.sender === 'therapist' ? `${t('chat.you')}: ` : ''}${r.last.body}` : t('chat.noMessages')}
                  </span>
                </span>
                {r.unread > 0 && <span className="flex h-5 min-w-5 flex-none items-center justify-center rounded-full bg-primary px-1.5 text-[11px] font-bold text-on-primary">{r.unread}</span>}
              </button>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
