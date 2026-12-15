// The client form: only the name is required. The rest sits in groups that expand when needed:
// 14 fields in a single grid read like an immigration-office questionnaire (research 5).
import { useEffect, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { ChevronDown } from 'lucide-react';
import { clsx } from 'clsx';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { todayISO } from '@/lib/format';
import type { Client } from '@/lib/types';
import { Dialog } from '@/components/ui/Dialog';
import { Field, Input, Select, Textarea } from '@/components/ui/Field';
import { DateField } from '@/components/ui/DatePicker';
import { Button } from '@/components/ui/Button';
import { TagInput } from './TagInput';

const CHANNELS = ['', 'mindly', 'in_person', 'skype', 'other'];
const STATUSES = ['active', 'paused', 'finished'];
const RISKS = ['', 'low', 'medium', 'high'];
const COUNTRIES = ['UA', 'PL', 'DE', 'CZ', 'ES', 'PT', 'GB', 'US', 'CA', 'IL'];

/** A field group: a sentence heading, with what is already filled in underneath; expands on click. */
function Group({ title, summary, open, onToggle, children }: { title: string; summary?: string; open: boolean; onToggle: () => void; children: React.ReactNode }) {
  return (
    <div className="rounded-[14px] bg-panel-2">
      <button type="button" onClick={onToggle} className="flex w-full items-center gap-2 px-4 py-3 text-left">
        <span className="font-display text-[14px] font-bold">{title}</span>
        {!open && summary && <span className="min-w-0 flex-1 truncate text-[13px] text-text-3">{summary}</span>}
        <ChevronDown size={16} className={clsx('ml-auto flex-none text-text-3 transition-transform', open && 'rotate-180')} />
      </button>
      {open && <div className="grid gap-3 px-4 pb-4 sm:grid-cols-2">{children}</div>}
    </div>
  );
}

export function ClientFormDialog({ open, onOpenChange, client, onSaved }: { open: boolean; onOpenChange: (o: boolean) => void; client?: Client | null; onSaved?: (c: Client) => void }) {
  const { t } = useT();
  const qc = useQueryClient();
  const { data: tagOptions = [] } = useQuery({ queryKey: keys.tags, queryFn: api.clientTags, enabled: open });
  // the practice's standard rate and currency: a therapist sets them once in the settings, and a new
  // client used to be created with neither, because nothing in the product ever read them back
  const { data: prefs } = useQuery({ queryKey: keys.settings, queryFn: api.settings, enabled: open && !client });
  const [tags, setTags] = useState<string[]>(client?.tags ?? []);
  const [startedOn, setStartedOn] = useState(client?.started_on ?? '');
  // This dialog is mounted for as long as the screen is, and only its content unmounts — so a value
  // kept in state here is read once and then never again. `defaultValue` on a native input was not:
  // it was read each time the field appeared. The day the dialog opens is the day it shows.
  useEffect(() => { if (open) setStartedOn(client?.started_on ?? ''); }, [open, client?.started_on]);
  const [groups, setGroups] = useState<Record<string, boolean>>({ contact: !!client, money: !!client, risk: !!client?.risk_level });
  const toggle = (g: string) => setGroups((s) => ({ ...s, [g]: !s[g] }));
  const save = useMutation({
    mutationFn: (data: Record<string, unknown>) => (client ? api.patchClient(client.id, data) : api.createClient(data as Partial<Client>)),
    onSuccess: (c) => { qc.invalidateQueries({ queryKey: ['clients'] }); qc.invalidateQueries({ queryKey: ['client', String(c.id)] }); qc.invalidateQueries({ queryKey: keys.tags }); onOpenChange(false); onSaved?.(c); },
    onError: (e) => toast.error((e as Error).message),
  });
  const c = client ?? { name: '', channel: '', status: 'active', started_on: '', frequency: '', rate: '', note: '', email: '', phone: '', risk_level: '',
    fee_default: prefs?.default_fee ? prefs.default_fee : null, currency: prefs?.currency || 'UAH', city: '', country_code: 'UA' };
  const submit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const d = Object.fromEntries(new FormData(e.currentTarget).entries()) as Record<string, string>;
    // a collapsed group has no fields in the form — so we keep whatever was there before
    save.mutate({
      name: d.name, channel: d.channel ?? c.channel, status: d.status ?? c.status, started_on: (d.started_on ?? c.started_on) || null, tags, note: d.note ?? c.note,
      email: d.email ?? c.email, phone: d.phone ?? c.phone, city: d.city ?? c.city ?? '', country_code: (d.country_code ?? c.country_code) || 'UA',
      fee_default: 'fee_default' in d ? (d.fee_default ? Number(d.fee_default) : null) : c.fee_default, currency: (d.currency ?? c.currency) || 'UAH', frequency: d.frequency ?? c.frequency, rate: d.rate ?? c.rate,
      risk_level: d.risk_level ?? c.risk_level,
    });
  };
  const contactSummary = [c.email, c.phone, c.city].filter(Boolean).join(' · ');
  const moneySummary = [c.fee_default !== null && c.fee_default !== undefined ? `${c.fee_default} ${c.currency}` : '', c.frequency].filter(Boolean).join(' · ');
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title={client ? t('client.edit') : t('client.new')}>
      <form onSubmit={submit} className="grid gap-3">
        <Field label={t('client.name')}><Input name="name" defaultValue={c.name} required maxLength={200} autoFocus placeholder={t('client.namePlaceholder')} /></Field>
        <div className="grid gap-3 sm:grid-cols-3">
          <Field label={t('client.channel')}><Select name="channel" defaultValue={c.channel}>{CHANNELS.map((v) => <option key={v} value={v}>{t(`channel.${v || 'none'}`)}</option>)}</Select></Field>
          <Field label={t('client.status')}><Select name="status" defaultValue={c.status}>{STATUSES.map((v) => <option key={v} value={v}>{t(`status.${v}`)}</option>)}</Select></Field>
          <DateField label={t('client.startedOn')} name="started_on" value={startedOn} onChange={setStartedOn} max={todayISO()} />
        </div>
        <Field label={t('client.tags')}><TagInput value={tags} onChange={setTags} suggestions={tagOptions} /></Field>
        <Group title={t('client.group.contact')} summary={contactSummary} open={!!groups.contact} onToggle={() => toggle('contact')}>
          <Field label={t('client.email')}><Input name="email" type="email" defaultValue={c.email} maxLength={254} /></Field>
          <Field label={t('client.phone')}><Input name="phone" defaultValue={c.phone} maxLength={40} /></Field>
          <Field label={t('client.city')} hint={t('client.cityHint')}><Input name="city" defaultValue={c.city} maxLength={120} /></Field>
          <Field label={t('client.country')}><Select name="country_code" defaultValue={c.country_code}>{COUNTRIES.map((v) => <option key={v}>{v}</option>)}</Select></Field>
        </Group>
        <Group title={t('client.group.money')} summary={moneySummary} open={!!groups.money} onToggle={() => toggle('money')}>
          <Field label={t('client.fee')}><Input name="fee_default" type="number" min={0} step="1" defaultValue={c.fee_default ?? ''} /></Field>
          <Field label={t('client.currency')}><Select name="currency" defaultValue={c.currency}>{['UAH', 'EUR', 'USD', 'PLN', 'GBP'].map((v) => <option key={v}>{v}</option>)}</Select></Field>
          <Field label={t('client.frequency')}><Input name="frequency" defaultValue={c.frequency} maxLength={100} placeholder={t('client.frequencyPlaceholder')} /></Field>
          <Field label={t('client.rate')}><Input name="rate" defaultValue={c.rate} maxLength={100} /></Field>
        </Group>
        <Group title={t('client.risk')} summary={c.risk_level ? t(`risk.${c.risk_level}`) : t('risk.none')} open={!!groups.risk} onToggle={() => toggle('risk')}>
          <Field label={t('client.risk')}><Select name="risk_level" defaultValue={c.risk_level}>{RISKS.map((v) => <option key={v} value={v}>{t(`risk.${v || 'none'}`)}</option>)}</Select></Field>
        </Group>
        <Field label={t('client.note')}><Textarea name="note" defaultValue={c.note} rows={2} /></Field>
        <div className="flex justify-end gap-2"><Button type="button" variant="ghost" onClick={() => onOpenChange(false)}>{t('common.cancel')}</Button><Button type="submit" variant="primary" loading={save.isPending}>{t('common.save')}</Button></div>
      </form>
    </Dialog>
  );
}
