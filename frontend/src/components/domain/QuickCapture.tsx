// Quick capture: the thought first, the recipient second. A client need not be picked at all —
// "no client" is an equal option, not an error (Taras, 2026-09-09).
// The draft lives in localStorage: the screen re-rendered, the tab closed — the text is still there.
import { useEffect, useRef, useState, type KeyboardEvent } from 'react';
import { toast } from 'sonner';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Mic, Square } from 'lucide-react';
import { offline } from '@/lib/offline';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { useDictation } from '@/lib/dictation';
import type { NoteKind } from '@/lib/types';
import { Button } from '@/components/ui/Button';
import { Select, Textarea } from '@/components/ui/Field';
import { Segmented } from '@/components/ui/Misc';

export function QuickCapture({ clientId = null, autofocus = false, onSaved, compact, options, defaultClientId = null }:
  { clientId?: number | null; autofocus?: boolean; onSaved?: () => void; compact?: boolean;
    options?: boolean; defaultClientId?: number | null }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const fixed = clientId !== null;
  const [text, setText] = useState(() => (fixed ? '' : offline.draft.get()));
  const [target, setTarget] = useState<number | null>(clientId ?? defaultClientId);
  const [kind, setKind] = useState<NoteKind>('note');
  const [busy, setBusy] = useState(false);
  const [hint, setHint] = useState('');
  const ref = useRef<HTMLTextAreaElement>(null);
  const { data: clients = [] } = useQuery({ queryKey: keys.clients({ summary: false }), queryFn: () => api.clients({ summary: false }), enabled: !!options });

  useEffect(() => { if (autofocus) ref.current?.focus(); }, [autofocus]);
  useEffect(() => { if (!fixed) setTarget(defaultClientId); }, [defaultClientId, fixed]);

  const dictation = useDictation(lang, (chunk) => {
    setText((prev) => {
      const next = prev ? `${prev} ${chunk}` : chunk;
      if (!fixed) offline.draft.set(next);
      return next;
    });
  });

  const save = async () => {
    const value = text.trim();
    if (!value) return;
    setBusy(true);
    try {
      const res = await offline.saveNote(value, fixed ? clientId : target, kind);
      setText('');
      if (!fixed) offline.draft.set('');
      setHint(res.pending ? t('capture.savedOffline') : '');
      if (!res.pending) toast.success(t('capture.saved'));
      qc.invalidateQueries({ queryKey: ['notes'] });
      qc.invalidateQueries({ queryKey: ['today'] });
      qc.invalidateQueries({ queryKey: ['feed'] });
      onSaved?.();
    } catch (err) {
      toast.error((err as Error).message);
    } finally {
      setBusy(false);
      ref.current?.focus();
    }
  };

  const onKey = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); save(); }
  };

  return (
    <div>
      <Textarea ref={ref} value={text} rows={compact ? 2 : 3} placeholder={fixed ? t('note.placeholderClient') : t('capture.placeholder')}
        onChange={(e) => { setText(e.target.value); if (!fixed) offline.draft.set(e.target.value); }} onKeyDown={onKey}
        className={compact ? '' : 'text-[17px]'} />

      {options && (
        <div className="mt-2 flex flex-wrap items-center gap-2">
          <Select value={target ?? ''} onChange={(e) => setTarget(e.target.value ? Number(e.target.value) : null)}
            aria-label={t('capture.client')} className="max-w-[14rem]">
            <option value="">{t('capture.noClient')}</option>
            {clients.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </Select>
          <Segmented label={t('note.kind')} value={kind} onChange={(v) => setKind(v as NoteKind)}
            options={[{ value: 'note', label: t('note.kind.note') }, { value: 'memo', label: t('note.kind.memo') }]} />
        </div>
      )}

      <div className="mt-2 flex items-center justify-between gap-2">
        <span className="text-xs text-warning">{hint}</span>
        <div className="flex items-center gap-2">
          {dictation.supported && (
            <Button size="sm" variant={dictation.active ? 'accent' : 'secondary'} onClick={dictation.toggle}>
              {dictation.active ? <><Square size={14} />{t('session.stop')}</> : <><Mic size={14} />{t('session.dictate')}</>}
            </Button>
          )}
          <Button variant="primary" onClick={save} loading={busy} disabled={!text.trim()}>{t('capture.save')}</Button>
        </div>
      </div>
    </div>
  );
}
