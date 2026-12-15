// Pick a client in one tap: search plus a list. Returns a client or null.
import { useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import type { Client } from '@/lib/types';
import { Dialog } from '@/components/ui/Dialog';
import { Input } from '@/components/ui/Field';
import { Avatar } from '@/components/ui/Avatar';

export function ClientPicker({ open, onOpenChange, onPick, title }: { open: boolean; onOpenChange: (o: boolean) => void; onPick: (c: Client) => void; title?: string }) {
  const { t } = useT();
  const [q, setQ] = useState('');
  const { data } = useQuery({ queryKey: keys.clients({ summary: false }), queryFn: () => api.clients({ summary: false }), enabled: open });
  // A finished client is not somebody you assign a method to or file a note under: «Архів Тест», whose
  // own card said the work ended in September, was offered first in «Кому призначити». Typing a name
  // still finds them — ending the work is not erasing the person.
  const rows = useMemo(() => {
    const n = q.trim().toLowerCase();
    return (data ?? [])
      .filter((c) => (n ? true : c.status === 'active'))
      .filter((c) => !n || c.name.toLowerCase().includes(n) || c.tags.some((x) => x.toLowerCase().includes(n)));
  }, [data, q]);
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title={title ?? t('note.attachTo')}>
      <Input autoFocus type="search" value={q} onChange={(e) => setQ(e.target.value)} placeholder={t('client.search')} />
      <div className="mt-3 max-h-[50vh] overflow-y-auto -mx-2">
        {rows.map((c) => (
          <button key={c.id} onClick={() => { onPick(c); onOpenChange(false); }} className="flex w-full items-center gap-3 rounded-xl px-2 py-2 text-left hover:bg-panel-2">
            <Avatar name={c.name} size="sm" /><span className="font-semibold">{c.name}</span>
            {c.status !== 'active' && <span className="text-xs text-text-3">· {t(`status.${c.status}`)}</span>}
            <span className="ml-auto text-xs text-text-3">{c.tags.slice(0, 2).join(' · ')}</span>
          </button>
        ))}
        {!rows.length && <div className="px-2 py-6 text-center text-sm text-text-3">{data?.length ? t('client.noMatch') : t('client.none')}</div>}
      </div>
    </Dialog>
  );
}
