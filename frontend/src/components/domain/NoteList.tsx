// The note list: the same one for "Unattached" and for the client card.
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { Trash2, Undo2 } from 'lucide-react';
import { api } from '@/lib/api';
import { offline } from '@/lib/offline';
import { useT } from '@/lib/i18n';
import { fmtDateTime } from '@/lib/format';
import type { Note, PendingNote } from '@/lib/types';
import { Button } from '@/components/ui/Button';
import { Chip, EmptyState } from '@/components/ui/Card';
import { ClientPicker } from './ClientPicker';
import { Link } from 'react-router-dom';

type Row = (Note & { pending?: false }) | (PendingNote & { id?: undefined; pending: true; client_uuid: string });

export function NoteList({ notes, pending = [], mode = 'unattached', clientNames }:
  { notes: Note[]; pending?: PendingNote[]; mode?: 'unattached' | 'client' | 'search'; clientNames?: Record<number, string> }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const [picking, setPicking] = useState<number | null>(null);
  const invalidate = () => { qc.invalidateQueries({ queryKey: ['notes'] }); qc.invalidateQueries({ queryKey: ['today'] }); qc.invalidateQueries({ queryKey: ['clients'] }); };
  const attach = useMutation({ mutationFn: ({ id, clientId }: { id: number; clientId: number | null }) => api.attachNote(id, clientId), onSuccess: invalidate, onError: (e) => toast.error((e as Error).message) });
  const remove = useMutation({ mutationFn: (id: number) => api.deleteNote(id), onSuccess: invalidate });
  const rows: Row[] = [...pending.map((p) => ({ ...p, pending: true as const })), ...notes.map((n) => ({ ...n, pending: false as const }))];

  if (!rows.length) return <EmptyState title={t('note.none')} />;
  return (
    <div className="divide-y divide-line">
      {rows.map((n) => (
        <div key={n.client_uuid} className={`flex items-start gap-3 px-4 py-3 ${n.pending ? 'opacity-70' : ''}`}>
          <div className="min-w-0 flex-1">
            <div className="whitespace-pre-wrap break-words">{n.text}</div>
            <div className="mt-1 flex flex-wrap items-center gap-2 text-xs text-text-3">
              {fmtDateTime(n.captured_at, lang)}
              {n.pending && (n.error
                ? <Chip tone="danger" title={n.error}>{t('note.rejected')}</Chip>
                : <Chip tone="warn">{t('note.pending')}</Chip>)}
              {mode === 'search' && !n.pending && (n.client_id ? <Link to={`/clients/${n.client_id}`}><Chip tone="active">{clientNames?.[n.client_id] ?? '#' + n.client_id}</Chip></Link> : <Chip>{t('note.unattached')}</Chip>)}
            </div>
          </div>
          {!n.pending && (mode === 'unattached' || (mode === 'search' && !n.client_id)) && (
            <Button variant="accent" size="sm" onClick={() => setPicking(n.id)}>{t("note.attach")}</Button>
          )}
          {!n.pending && mode === 'client' && (
            <Button variant="ghost" size="icon" title={t('note.detach')} onClick={() => attach.mutate({ id: n.id, clientId: null })}><Undo2 size={16} /></Button>
          )}
          <Button variant="ghost" size="icon" title={t('common.delete')} onClick={() => (n.pending ? offline.removePending(n.client_uuid).then(invalidate) : remove.mutate(n.id))}><Trash2 size={16} /></Button>
        </div>
      ))}
      <ClientPicker open={picking !== null} onOpenChange={(o) => !o && setPicking(null)}
        onPick={(c) => { if (picking !== null) attach.mutate({ id: picking, clientId: c.id }, { onSuccess: () => toast.success(`${t('note.attached')} ${c.name}`) }); }} />
    </div>
  );
}
