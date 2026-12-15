// Search everything (⌘K): clients, notes, sessions plus quick jumps.
import { Command } from 'cmdk';
import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { BookOpen, CalendarDays, CheckSquare, FileText, Home, Search, StickyNote, User, Users } from 'lucide-react';
import * as D from '@radix-ui/react-dialog';
import { api } from '@/lib/api';
import { useT } from '@/lib/i18n';
import type { SearchHit } from '@/lib/types';

export function CommandPalette({ open, onOpenChange }: { open: boolean; onOpenChange: (o: boolean) => void }) {
  const { t } = useT();
  const nav = useNavigate();
  const [q, setQ] = useState('');
  const [hits, setHits] = useState<SearchHit[]>([]);

  useEffect(() => {
    if (!open) { setQ(''); setHits([]); return; }
  }, [open]);

  useEffect(() => {
    if (q.trim().length < 2) { setHits([]); return; }
    const id = window.setTimeout(() => { api.search(q).then(setHits).catch(() => setHits([])); }, 180);
    return () => window.clearTimeout(id);
  }, [q]);

  const go = (path: string) => { onOpenChange(false); nav(path); };
  // what was typed, found in the line: a snippet with nothing marked leaves the eye to search twice
  const mark = (text: string, needle: string) => {
    const n = needle.trim();
    if (n.length < 2) return text;
    const at = text.toLowerCase().indexOf(n.toLowerCase());
    if (at < 0) return text;
    return <>{text.slice(0, at)}<mark className="bg-transparent font-semibold text-text">{text.slice(at, at + n.length)}</mark>{text.slice(at + n.length)}</>;
  };
  const icon = (type: string) => (type === 'client' ? <User size={16} />
    : type === 'note' ? <StickyNote size={16} />
    : type === 'homework' ? <CheckSquare size={16} />
    : type === 'method' ? <BookOpen size={16} />
    : <FileText size={16} />);
  const target = (h: SearchHit) => (h.type === 'client' ? `/clients/${h.id}`
    : h.type === 'session' ? `/clients/${h.client_id}/sessions/${h.id}`
    : h.type === 'method' ? `/methods?open=${h.id}`
    : h.type === 'homework' ? `/clients/${h.client_id}?tab=between`
    : h.client_id ? `/clients/${h.client_id}?tab=notes` : '/');

  return (
    <D.Root open={open} onOpenChange={onOpenChange}>
      <D.Portal>
        <D.Overlay className="fixed inset-0 z-40 bg-[var(--backdrop)] fade-in" />
        <D.Content className="fixed left-1/2 top-[10vh] z-50 w-[calc(100%-24px)] max-w-xl -translate-x-1/2 overflow-hidden rounded-2xl border border-line bg-panel shadow-lg pop-in outline-none">
          <D.Title className="sr-only">{t('common.search')}</D.Title>
          <D.Description className="sr-only">{t('nav.search')}</D.Description>
          <Command shouldFilter={false} label={t('common.search')}>
            <div className="flex items-center gap-2 border-b border-line px-4">
              <Search size={18} className="text-text-3" />
              <Command.Input autoFocus value={q} onValueChange={setQ} placeholder={t('nav.search')} className="h-12 w-full bg-transparent outline-none placeholder:text-text-3" />
            </div>
            <Command.List className="max-h-[60vh] overflow-y-auto p-2">
              {q.trim().length < 2 && (
                <Command.Group heading={<span className="px-2 text-[11px] font-bold uppercase tracking-wider text-text-3">LYRA</span>}>
                  {[['/', 'nav.today', Home], ['/clients', 'nav.clients', Users], ['/calendar', 'nav.calendar', CalendarDays]].map(([to, key, Icon]) => (
                    <Command.Item key={to as string} value={key as string} onSelect={() => go(to as string)} className="flex cursor-pointer items-center gap-3 rounded-lg px-3 py-2 text-sm data-[selected=true]:bg-panel-3">
                      {(() => { const I = Icon as typeof Home; return <I size={16} className="text-text-3" />; })()}{t(key as string)}
                    </Command.Item>
                  ))}
                </Command.Group>
              )}
              {hits.map((h) => (
                <Command.Item key={`${h.type}-${h.id}`} value={`${h.type}-${h.id}`} onSelect={() => go(target(h))} className="flex cursor-pointer items-start gap-3 rounded-lg px-3 py-2 text-sm data-[selected=true]:bg-panel-3">
                  <span className="mt-0.5 text-text-3">{icon(h.type)}</span>
                  <span className="min-w-0">
                    <span className="block font-semibold">{h.type === 'client' || h.type === 'method' ? h.title : h.client_name || t('note.unattached')}{h.type === 'session' && <span className="ml-2 font-normal text-text-3">{h.title}</span>}</span>
                    {h.snippet && <span className="block truncate text-text-3">{mark(h.snippet, q)}</span>}
                  </span>
                </Command.Item>
              ))}
              {q.trim().length >= 2 && !hits.length && <Command.Empty className="px-3 py-6 text-center text-sm text-text-3">{t('client.noMatch')}</Command.Empty>}
            </Command.List>
          </Command>
        </D.Content>
      </D.Portal>
    </D.Root>
  );
}
