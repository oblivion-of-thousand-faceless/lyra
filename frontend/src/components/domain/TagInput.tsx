import { useState, type KeyboardEvent } from 'react';
import { X } from 'lucide-react';
import { useT } from '@/lib/i18n';

export function TagInput({ value, onChange, suggestions = [] }: { value: string[]; onChange: (v: string[]) => void; suggestions?: string[] }) {
  const { t } = useT();
  const [draft, setDraft] = useState('');
  const add = (tag: string) => { const s = tag.trim(); if (s && !value.includes(s)) onChange([...value, s]); setDraft(''); };
  const onKey = (e: KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Enter' || e.key === ',') { e.preventDefault(); add(draft); }
    else if (e.key === 'Backspace' && !draft && value.length) onChange(value.slice(0, -1));
  };
  const hints = suggestions.filter((s) => !value.includes(s) && (!draft || s.toLowerCase().includes(draft.toLowerCase()))).slice(0, 6);
  return (
    <div>
      <div className="flex min-h-10 flex-wrap items-center gap-1.5 rounded-[10px] border border-line-strong bg-panel px-2 py-1.5 focus-within:border-primary focus-within:ring-4 focus-within:ring-primary-soft">
        {value.map((tag) => (
          <span key={tag} className="inline-flex items-center gap-1 rounded-full bg-primary-soft px-2 py-0.5 text-xs font-semibold text-primary">{tag}<button type="button" onClick={() => onChange(value.filter((x) => x !== tag))} aria-label={t('common.delete')}><X size={12} /></button></span>
        ))}
        <input value={draft} onChange={(e) => setDraft(e.target.value)} onKeyDown={onKey} onBlur={() => draft && add(draft)} placeholder={t('client.tagsPlaceholder')} className="min-w-[120px] flex-1 bg-transparent text-sm outline-none placeholder:text-text-3" />
      </div>
      {hints.length > 0 && <div className="mt-1 flex flex-wrap gap-1">{hints.map((s) => <button type="button" key={s} onClick={() => add(s)} className="rounded-full bg-panel-3 px-2 py-0.5 text-xs text-text-2 hover:bg-line">{s}</button>)}</div>}
    </div>
  );
}
