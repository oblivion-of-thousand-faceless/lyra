// What the therapist decides before handing an app to a client: what they may do inside it
// and what is prepared for them. The client then opens something already set up, instead of an
// empty app with a manual (Taras, 2026-09-18).
//
// Every switch and every field here comes from the app's own manifest. This file used to know that
// there are four rights and what they are called, that a programme is a «marathon», that it runs
// 7–90 days and may have a rest day — all of it true of one app, and all of it written here, so a
// second app would have needed a second dialog. Now it needs a manifest.
import { useState } from 'react';
import type { AppCapabilities, AppOut, AppSetupField } from '@/lib/types';
import { useT } from '@/lib/i18n';
import { fmtDate } from '@/lib/format';
import { Button } from '@/components/ui/Button';
import { Dialog } from '@/components/ui/Dialog';
import { Switch } from '@/components/ui/Misc';
import { Field, Input, Select, Textarea } from '@/components/ui/Field';

type Value = string | number | boolean | null;

export function AppSetupDialog({ app, open, onOpenChange, onSubmit, onRestore, busy }:
  { app: AppOut | null; open: boolean; onOpenChange: (o: boolean) => void; busy?: boolean;
    onSubmit: (p: { capabilities: Record<string, boolean>; setup: Record<string, unknown> }) => void;
    onRestore?: (name: string) => void }) {
  const { t, lang } = useT();
  const rightsOf = app?.manifest?.capabilities ?? [];
  const fields = app?.manifest?.setup ?? [];
  const current = app?.progress?.capabilities;
  const fresh = app?.progress?.fresh_from;
  const connected = !!app?.connected;
  const [rights, setRights] = useState<AppCapabilities>(
    () => current ?? Object.fromEntries(rightsOf.map((r) => [r.key, r.default])));
  const [values, setValues] = useState<Record<string, Value>>(
    () => Object.fromEntries(fields.map((f) => [f.key, f.default ?? (f.type === 'toggle' ? false : f.type === 'text' ? '' : f.type === 'number' ? f.min ?? 0 : null)])));
  const set = (key: string, v: Value) => setValues((old) => ({ ...old, [key]: v }));
  const shown = (f: AppSetupField) => !f.when || values[f.when] === true;

  /** Only what is visible and filled in: a field behind a switched-off toggle is not the therapist's word. */
  const setup = () => {
    const out: Record<string, unknown> = {};
    fields.filter(shown).forEach((f) => {
      const v = values[f.key];
      if (f.type === 'text') { if (typeof v === 'string' && v.trim()) out[f.key] = v.trim(); }
      else if (f.type === 'toggle') { if (v === true) out[f.key] = true; }
      else out[f.key] = v;
    });
    return out;
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange} title={connected ? t('apps.rightsTitle') : t('apps.setupTitle')}
      footer={<>
        <Button variant="ghost" onClick={() => onOpenChange(false)}>{t('common.cancel')}</Button>
        <Button variant="primary" loading={busy} onClick={() => onSubmit({ capabilities: rights, setup: connected ? {} : setup() })}>
          {connected ? t('common.save') : t('apps.connect')}
        </Button>
      </>}
      description={app?.name}>
      <div className="grid gap-4">
        {rightsOf.length > 0 && (
          <div>
            <div className="mb-2 font-display text-[15px] font-bold">{t('apps.rights')}</div>
            <div className="grid gap-2">
              {rightsOf.map((r) => (
                <div key={r.key} className="grid gap-1">
                  <label className="flex items-center justify-between gap-3 rounded-inner bg-panel-2 px-4 py-3">
                    <span className="min-w-0">
                      <span className="block text-[14px] font-medium">{r.label?.[lang] ?? r.key}</span>
                      {r.hint?.[lang] && <span className="block text-[13px] text-text-3">{r.hint[lang]}</span>}
                    </span>
                    <Switch checked={!!rights[r.key]} onCheckedChange={(v) => setRights({ ...rights, [r.key]: v })} name={r.label?.[lang] ?? r.key} />
                  </label>
                  {/* switched off and on again means a clean slate for the client; a slip of a switch
                      should not cost them their history, so the way back sits right here */}
                  {fresh?.[r.key] && onRestore && (
                    <div className="-mt-1 flex flex-wrap items-center gap-2 px-4 text-[13px] text-text-3">
                      <span>{t('apps.right.fresh', { date: fmtDate(fresh[r.key], lang, 'd MMM') })}</span>
                      <button type="button" onClick={() => onRestore(r.key)} className="font-semibold text-primary hover:underline">
                        {t('apps.right.restore')}
                      </button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          </div>
        )}

        {!connected && fields.some(shown) && (
          <div>
            <div className="mb-2 font-display text-[15px] font-bold">{t('apps.setup')}</div>
            <div className="grid gap-3 sm:grid-cols-2">
              {fields.filter(shown).map((f) => (
                <div key={f.key} className={f.type === 'number' || f.type === 'weekday' ? '' : 'sm:col-span-2'}>
                  <SetupField field={f} value={values[f.key]} onChange={(v) => set(f.key, v)} />
                </div>
              ))}
            </div>
          </div>
        )}
      </div>
    </Dialog>
  );
}

/** One field of the app's form, by its declared type. An unknown type draws nothing rather than guessing. */
function SetupField({ field: f, value, onChange }: { field: AppSetupField; value: Value; onChange: (v: Value) => void }) {
  const { t, lang } = useT();
  const label = f.label?.[lang] ?? f.key;
  if (f.type === 'toggle') {
    return (
      <label className="flex items-center justify-between gap-3 rounded-inner bg-panel-2 px-4 py-3">
        <span className="min-w-0">
          <span className="block text-[14px] font-medium">{label}</span>
          {f.hint && <span className="block text-[13px] text-text-3">{f.hint[lang]}</span>}
        </span>
        <Switch checked={value === true} onCheckedChange={onChange} name={label} />
      </label>
    );
  }
  if (f.type === 'text') {
    return (
      <Field label={label}>
        <Textarea rows={3} maxLength={f.max} value={typeof value === 'string' ? value : ''}
          onChange={(e: React.ChangeEvent<HTMLTextAreaElement>) => onChange(e.target.value)} placeholder={f.placeholder?.[lang]} />
        {f.hint && <div className="mt-1 text-[13px] text-text-3">{f.hint[lang]}</div>}
      </Field>
    );
  }
  if (f.type === 'number') {
    const lo = f.min ?? 0, hi = f.max ?? 9999;
    // empty or not a number falls back to the default; zero is a number
    const clamp = (n: number) => Math.max(lo, Math.min(hi, Number.isFinite(n) ? n : typeof f.default === 'number' ? f.default : lo));
    return <NumberField label={label} lo={lo} hi={hi} value={typeof value === 'number' ? value : clamp(NaN)} clamp={clamp} onChange={onChange} />;
  }
  if (f.type === 'weekday') {
    return (
      <Field label={label}>
        <Select value={value === null ? '' : String(value)} onChange={(e) => onChange(e.target.value === '' ? null : Number(e.target.value))}>
          {f.nullable && <option value="">{f.none?.[lang] ?? '—'}</option>}
          {['0', '1', '2', '3', '4', '5', '6'].map((d) => <option key={d} value={d}>{t(`weekday.${d}`)}</option>)}
        </Select>
      </Field>
    );
  }
  return null;
}

/**
 * A number that can be typed. Clamping on every keystroke made most values unreachable: with a floor of
 * seven, the «3» of «30» became 7 and the «0» made it 70. What is being typed is kept as typed; the
 * limits apply when the field is left — and the value handed up is always inside them.
 */
function NumberField({ label, lo, hi, value, clamp, onChange }: {
  label: string; lo: number; hi: number; value: number; clamp: (n: number) => number; onChange: (v: number) => void;
}) {
  const [raw, setRaw] = useState(String(value));
  return (
    <Field label={label}>
      <Input type="number" inputMode="numeric" min={lo} max={hi} value={raw}
        onChange={(e) => { setRaw(e.target.value); onChange(clamp(e.target.value.trim() === '' ? NaN : Number(e.target.value))); }}
        onBlur={() => setRaw(String(clamp(raw.trim() === '' ? NaN : Number(raw))))} />
    </Field>
  );
}
