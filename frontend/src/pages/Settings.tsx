import { type FormEvent, useEffect, useRef, useState } from 'react';
import QRCode from 'qrcode';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { weekdayShort } from '@/lib/format';
import { useAuth } from '@/lib/auth';
import { clsx } from 'clsx';
import { applyTheme, readTheme, SKIN_MODE, THEMES, type Theme } from '@/lib/theme';
import type { Settings } from '@/lib/types';
import { Card, CardHeader } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { Field, Input, Select } from '@/components/ui/Field';
import { Kbd, PageHeader, Switch } from '@/components/ui/Misc';
import { Dialog } from '@/components/ui/Dialog';

/**
 * Every zone the browser knows, with a handful of likely ones first.
 *
 * A picker is better than free text — nobody types `Europe/Kyiv` from memory — but a list of fourteen
 * cities is worse than free text for the fifteenth practice: the zone is load-bearing for the schedule,
 * the portal and every hour on screen, and this was the only way to set it.
 */
const LIKELY = ['Europe/Kyiv', 'Europe/Warsaw', 'Europe/Berlin', 'Europe/London', 'Europe/Lisbon', 'UTC'];
function zones(stored: string): string[] {
  let all: string[] = [];
  try { all = Intl.supportedValuesOf('timeZone'); } catch { /* an older engine: the short list stands */ }
  return [...new Set([stored, ...LIKELY, ...all].filter(Boolean))];
}

export function SettingsPage() {
  const { t, lang, setLang } = useT();
  const { me, setMe } = useAuth();
  const qc = useQueryClient();
  const { data: s } = useQuery({ queryKey: keys.settings, queryFn: api.settings });
  // The toast names what was saved. Three buttons naming their own sections was half the fix: the thing a
  // person reads *after* pressing was still a bare «Збережено», so pressing the wrong Save still reported
  // success for fields it had not touched. `savedWhat` carries the section of whichever save is in flight.
  const savedWhat = useRef('settings.practice');
  const save = useMutation({
    mutationFn: (p: Partial<Settings>) => api.saveSettings(p),
    onSuccess: (d) => { qc.setQueryData(keys.settings, d); toast.success(`${t('common.saved')}: ${t(savedWhat.current)}`); },
    onError: (e) => toast.error((e as Error).message),
  });
  const [theme, setTheme] = useState<Theme>(readTheme);
  const [totp, setTotp] = useState<{ secret: string; uri: string } | null>(null);
  const [disable, setDisable] = useState(false);
  // Shown once and never again: the codes exist in that one response and nowhere else afterwards. They
  // are what stands between losing a phone and losing access to every client record.
  const [codes, setCodes] = useState<string[] | null>(null);
  const [regen, setRegen] = useState(false);
  const [del, setDel] = useState(false);

  const saveProfile = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const d = Object.fromEntries(new FormData(e.currentTarget).entries()) as Record<string, string>;
    try {
      setMe(await api.patchMe({ name: d.name, lang: d.lang as 'uk' | 'en' })); setLang(d.lang as 'uk' | 'en');
      toast.success(`${t('common.saved')}: ${t('settings.profile')}`);
    } catch (err) { toast.error((err as Error).message); }
  };
  const savePractice = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const d = Object.fromEntries(new FormData(e.currentTarget).entries()) as Record<string, string>;
    // checkboxes share a name, so they come out of `getAll`, not out of the flattened object
    const days = new FormData(e.currentTarget).getAll('work_days').map(Number).sort((a, b) => a - b);
    // A practice that works no days is not a practice, and the server says so with a 422. Substituting
    // Mon–Fri made that request succeed, show «Збережено», and re-tick five boxes the therapist had just
    // cleared — a Save that saved something else and said nothing.
    if (!days.length) { toast.error(t('settings.workDaysNone')); return; }
    savedWhat.current = 'settings.practice';
    save.mutate({ default_session_min: Number(d.default_session_min), default_fee: Number(d.default_fee || 0), currency: d.currency, default_template: d.default_template as Settings['default_template'], work_start: d.work_start, work_end: d.work_end, work_days: days, reminder_hours: Number(d.reminder_hours), retention_months: Number(d.retention_months), portal_display_name: d.portal_display_name, timezone: d.timezone });
  };
  const saveAttention = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    savedWhat.current = 'settings.attention';
    const d = Object.fromEntries(new FormData(e.currentTarget).entries()) as Record<string, string>;
    save.mutate(Object.fromEntries(Object.entries(d).map(([k, val]) => [k, Number(val)])) as unknown as Partial<Settings>);
  };
  const changePassword = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const f = e.currentTarget; const d = Object.fromEntries(new FormData(f).entries()) as Record<string, string>;
    try { await api.changePassword(d.current, d.password); toast.success(t('settings.passwordChanged')); f.reset(); } catch (err) { toast.error((err as Error).message); }
  };
  const totpCode = async (e: FormEvent<HTMLFormElement>, enable: boolean) => {
    e.preventDefault();
    const code = String(new FormData(e.currentTarget).get('code'));
    try {
      if (enable) {
        const r = await api.totpEnable(code);
        setMe(r);
        setCodes(r.recovery_codes);
      } else {
        setMe(await api.totpDisable(code));
      }
      setTotp(null); setDisable(false);
    } catch { toast.error(t('auth.badCode')); }
  };

  return (
    <div>
      <PageHeader title={t('settings.title')} />
      {/* a column flow rather than a grid: paired rows left ~300px of white beside «Портал клієнта»
          and «Штучний інтелект», because a grid row is as tall as its tallest card */}
      <div className="grid gap-4 lg:block lg:columns-2 lg:gap-4 [&>*]:mb-4 lg:[&>*]:break-inside-avoid">
        <Card className="p-4">
          <CardHeader title={t('settings.profile')} className="px-0 pt-0" />
          <form onSubmit={saveProfile} className="grid gap-3">
            <Field label={t('settings.name')}><Input name="name" defaultValue={me?.name} /></Field>
            <Field label={t('auth.email')}><Input value={me?.email ?? ''} disabled /></Field>
            <Field label={t('settings.lang')}><Select name="lang" defaultValue={me?.lang ?? lang}><option value="uk">Українська</option><option value="en">English</option></Select></Field>
            <Field label={t('settings.theme')}>
              {/* the same list the client has: three modes and the skins, because a therapist looks at
                  this screen all day and deserves the choice too (Taras, 2026-09-19) */}
              <div className="flex flex-wrap gap-1.5">
                {THEMES.map((v) => (
                  <button key={v} type="button" onClick={() => { setTheme(v); applyTheme(v); savedWhat.current = 'settings.theme'; save.mutate({ theme: v }); }}
                    className={clsx('flex items-center gap-2 rounded-full border px-3 py-2 text-[13px] font-semibold transition-colors',
                      theme === v ? 'border-primary bg-primary-soft text-primary' : 'border-line-strong hover:bg-panel-2')}>
                    {SKIN_MODE[v] && <span className={clsx('h-3.5 w-3.5 rounded-full border border-line-strong', `swatch-${v}`)} />}
                    {t(`portal.theme.${v}`)}
                  </button>
                ))}
              </div>
            </Field>
            <Button type="submit" variant="primary" className="justify-self-start">{t('settings.saveProfile')}</Button>
          </form>
        </Card>

        {s && (
          <Card className="p-4">
            <CardHeader title={t('settings.practice')} className="px-0 pt-0" />
            <form onSubmit={savePractice} className="grid gap-3 sm:grid-cols-2">
              <Field label={t('settings.defaultMin')}><Input name="default_session_min" type="number" min={5} max={600} defaultValue={s.default_session_min} /></Field>
              <Field label={t('settings.defaultTemplate')}><Select name="default_template" defaultValue={s.default_template}>{['protocol', 'soap', 'dap', 'birp'].map((x) => <option key={x} value={x}>{t(`template.${x}`)}</option>)}</Select></Field>
              <Field label={t('settings.defaultFee')}><Input name="default_fee" type="number" min={0} defaultValue={s.default_fee} /></Field>
              <Field label={t('settings.currency')}><Select name="currency" defaultValue={s.currency}>{['UAH', 'EUR', 'USD', 'PLN', 'GBP'].map((c) => <option key={c}>{c}</option>)}</Select></Field>
              <Field label={t('settings.workHours')}><div className="flex items-center gap-2"><Input name="work_start" type="time" defaultValue={s.work_start} className="min-w-0 flex-1" /><span className="flex-none">–</span><Input name="work_end" type="time" defaultValue={s.work_end} className="min-w-0 flex-1" /></div></Field>
              {/* the days the practice works. Nothing in the product could set them, so a therapist who
                  sees people on Saturdays had a client whose own day the portal would not offer — and
                  whose undo of a move the schedule refused, silently */}
              <Field label={t('settings.workDays')} className="sm:col-span-2">
                <div className="flex flex-wrap gap-1.5">
                  {[1, 2, 3, 4, 5, 6, 7].map((d) => (
                    <label key={d} className="cursor-pointer">
                      <input type="checkbox" name="work_days" value={d} defaultChecked={s.work_days.includes(d)} className="peer sr-only" />
                      <span className="inline-flex h-9 min-w-9 items-center justify-center rounded-field border border-line px-3 text-[13px] font-semibold text-text-2 peer-checked:border-cta peer-checked:bg-cta peer-checked:text-cta-ink peer-focus-visible:ring-2 peer-focus-visible:ring-primary">
                        {weekdayShort(t, d)}
                      </span>
                    </label>
                  ))}
                </div>
              </Field>
              {/* a zone is an IANA name, and nobody types those from memory: the list is the ones a
                  practice here actually sits in, plus whatever is already stored */}
              <Field label={t('settings.timezone')}>
                <Select name="timezone" defaultValue={s.timezone}>
                  {zones(s.timezone).map((z) => <option key={z} value={z}>{z}</option>)}
                </Select>
              </Field>
              <Field label={t('settings.reminderHours')}><Input name="reminder_hours" type="number" min={1} max={168} defaultValue={s.reminder_hours} /></Field>
              <Field label={t('settings.retention')}><Input name="retention_months" type="number" min={1} max={240} defaultValue={s.retention_months} /></Field>
              <Field label={t('settings.portalName')} className="sm:col-span-2"><Input name="portal_display_name" defaultValue={s.portal_display_name} placeholder={me?.name} /></Field>
              <Button type="submit" variant="primary" className="justify-self-start" loading={save.isPending}>{t('settings.savePractice')}</Button>
            </form>
          </Card>
        )}

        {s && (
          <Card className="p-4">
            <CardHeader title={t('settings.portal')} sub={t('settings.portalHint')} className="px-0 pt-0" />
            {/* the client's portal can move a meeting inside a window the practice sets. It was on by
                default with no way to turn it off, which is a decision about someone's calendar being
                made for them. */}
            <div className="grid gap-3">
              <Switch checked={s.portal_self_change} onCheckedChange={(v) => { savedWhat.current = 'settings.portal'; save.mutate({ portal_self_change: v }); }}
                label={t('settings.portalSelfChange')} />
              <Field label={t('settings.portalWindow')} hint={t('settings.portalWindowHint')}>
                <Select value={String(s.portal_change_window_hours)} onChange={(e) => { savedWhat.current = 'settings.portal'; save.mutate({ portal_change_window_hours: Number(e.target.value) }); }}
                  disabled={!s.portal_self_change}>
                  {[24, 48, 72, 168].map((h) => <option key={h} value={h}>{t('settings.portalWindowValue', { hours: h })}</option>)}
                </Select>
              </Field>
            </div>
          </Card>
        )}

        {s && (
          <Card className="p-4">
            <CardHeader title={t('settings.attention')} sub={t('settings.attentionHint')} className="px-0 pt-0" />
            <form onSubmit={saveAttention} className="grid gap-3 sm:grid-cols-2">
              <Field label={t('settings.attention.scoreDelta')} hint={t('settings.attention.scoreDeltaHint')}>
                <Input name="attention_score_delta" type="number" min={1} max={27} defaultValue={s.attention_score_delta} /></Field>
              <Field label={t('settings.attention.noSession')}>
                <Input name="attention_no_session_days" type="number" min={7} max={180} defaultValue={s.attention_no_session_days} /></Field>
              <Field label={t('settings.attention.lowMoodCount')} hint={t('settings.attention.lowMoodHint')}>
                <Input name="attention_low_mood_count" type="number" min={2} max={7} defaultValue={s.attention_low_mood_count} /></Field>
              <Field label={t('settings.attention.lowMoodMax')}>
                <Input name="attention_low_mood_max" type="number" min={1} max={3} defaultValue={s.attention_low_mood_max} /></Field>
              <Field label={t('settings.attention.lowMoodDays')}>
                <Input name="attention_low_mood_days" type="number" min={1} max={30} defaultValue={s.attention_low_mood_days} /></Field>
              <Field label={t('settings.attention.quietDays')} hint={t('settings.attention.quietHint')}>
                <Input name="attention_quiet_days" type="number" min={3} max={90} defaultValue={s.attention_quiet_days} /></Field>
              <Button type="submit" variant="primary" className="justify-self-start" loading={save.isPending}>{t('settings.saveAttention')}</Button>
            </form>
            <div className="mt-3 grid gap-2 border-t border-line pt-3">
              <Switch checked={s.attention_quiet_enabled} onCheckedChange={(v) => save.mutate({ attention_quiet_enabled: v })} label={t('settings.attention.quietEnabled')} />
              <Switch checked={s.attention_events_enabled} onCheckedChange={(v) => save.mutate({ attention_events_enabled: v })} label={t('settings.attention.eventsEnabled')} />
            </div>
          </Card>
        )}

        {s && (
          <Card className="p-4">
            <CardHeader title={t('settings.ai')} className="px-0 pt-0" />
            <Switch checked={s.ai_enabled} onCheckedChange={(v) => { savedWhat.current = 'settings.ai'; save.mutate({ ai_enabled: v }); }} label={t('settings.aiEnabled')} />
            <p className="mt-2 mb-0 text-sm text-text-3">{t('settings.aiHint')}</p>
          </Card>
        )}

        <Card className="p-4">
          <CardHeader title={t('settings.security')} className="px-0 pt-0" />
          <form onSubmit={changePassword} className="grid gap-3">
            <Field label={t('settings.currentPassword')}><Input name="current" type="password" required autoComplete="current-password" /></Field>
            <Field label={t('settings.newPassword')} hint={t('auth.passwordHint')}><Input name="password" type="password" required minLength={10} autoComplete="new-password" /></Field>
            <Button type="submit" className="justify-self-start">{t('settings.password')}</Button>
          </form>
          <div className="mt-5 flex items-center justify-between gap-3 rounded-xl bg-panel-2 p-3">
            <div><div className="font-semibold">{t('settings.totp')}</div><div className="text-xs text-text-3">{me?.totp_enabled ? t('settings.totpOn') : t('settings.totpOff')}</div></div>
            {me?.totp_enabled ? <Button size="sm" variant="danger" onClick={() => setDisable(true)}>{t('settings.totpDisable')}</Button>
              : <Button size="sm" variant="primary" onClick={async () => { try { setTotp(await api.totpSetup()); } catch (e) { toast.error((e as Error).message); } }}>{t('settings.totpEnable')}</Button>}
          </div>
          {me?.totp_enabled && (
            <div className="mt-2 flex flex-wrap items-center justify-between gap-2 rounded-xl bg-panel-2 p-3">
              <div>
                <div className="font-semibold">{t('settings.recoveryCodes')}</div>
                <div className={me.recovery_codes_left <= 2 ? 'text-xs font-semibold text-warning' : 'text-xs text-text-3'}>
                  {t('settings.recoveryLeft', { count: me.recovery_codes_left })}
                </div>
              </div>
              <Button size="sm" onClick={() => setRegen(true)}>{t('settings.recoveryNew')}</Button>
            </div>
          )}
        </Card>

        <Card className="p-4">
          <CardHeader title={t('settings.shortcuts')} className="px-0 pt-0" />
          <div className="divide-y divide-line">
            {[['settings.shortcut.search', ['⌘', 'K']], ['settings.shortcut.capture', ['N']], ['settings.shortcut.save', ['⌘', 'S']], ['settings.shortcut.close', ['Esc']]].map(([key, combo]) => (
              <div key={key as string} className="flex items-center justify-between gap-3 py-2.5 text-sm">
                <span>{t(key as string)}</span>
                <span className="flex flex-none gap-1">{(combo as string[]).map((k) => <Kbd key={k}>{k}</Kbd>)}</span>
              </div>
            ))}
          </div>
        </Card>

        <Card className="p-4">
          <CardHeader title={t('settings.data')} className="px-0 pt-0" />
          <div className="flex flex-wrap gap-2">
            <Button onClick={() => { window.location.href = api.accountExportUrl(); }}>{t('settings.exportAll')}</Button>
            <Button variant="danger" onClick={() => setDel(true)}>{t('settings.deleteAccount')}</Button>
          </div>
        </Card>
      </div>

      <Dialog open={!!totp} onOpenChange={(o) => !o && setTotp(null)} title={t('settings.totp')} description={t('settings.totpScan')}>
        {totp && (
          <form onSubmit={(e) => totpCode(e, true)} className="grid gap-3">
            <div className="grid place-items-center rounded-xl bg-white p-3"><QR text={totp.uri} /></div>
            <code className="break-all rounded-lg bg-panel-2 p-2 text-center text-xs">{totp.secret}</code>
            <Field label={t('settings.totpCode')}>
              <Input name="code" inputMode="numeric" pattern="\d{6}" maxLength={6} required autoFocus autoComplete="one-time-code"
                className="text-center text-2xl tracking-[.4em]" />
            </Field>
            <Button type="submit" variant="primary">{t('settings.totpEnable')}</Button>
          </form>
        )}
      </Dialog>
      <Dialog open={disable} onOpenChange={setDisable} title={t('settings.totpDisable')}>
        <form onSubmit={(e) => totpCode(e, false)} className="grid gap-3">
          {/* the field had no label, no placeholder and no `aria-label`: the whole dialog read
              «Вимкнути / Вимкнути / Вимкнути», and a reader announced an unnamed edit box */}
          {/* either factor: somebody who has lost their phone must still be able to switch this off */}
          <Field label={t('settings.totpCode')} hint={t('auth.totpOrRecovery')}>
            <Input name="code" inputMode="text" pattern="([0-9]{6}|[0-9A-Za-z]{5}[- ]?[0-9A-Za-z]{5})" maxLength={12}
              required autoFocus autoComplete="one-time-code" className="text-center text-2xl tracking-[.3em]" />
          </Field>
          <Button type="submit" variant="danger">{t('settings.totpDisable')}</Button>
        </form>
      </Dialog>
      {/* the sheet itself: no «Скасувати», because there is nothing to cancel and nowhere to see it again */}
      <Dialog open={!!codes} onOpenChange={(o) => !o && setCodes(null)} title={t('settings.recoveryCodes')}
        description={t('settings.recoveryOnce')}
        footer={<Button variant="primary" onClick={() => setCodes(null)}>{t('settings.recoveryKept')}</Button>}>
        <div className="grid gap-3">
          <div className="grid grid-cols-2 gap-1.5 rounded-inner bg-panel-2 p-3 font-mono text-[15px] tabular-nums">
            {(codes ?? []).map((c) => <span key={c}>{c}</span>)}
          </div>
          <div className="flex flex-wrap gap-2">
            <Button onClick={async () => {
              try { await navigator.clipboard.writeText((codes ?? []).join('\n')); toast.success(t('access.copied')); }
              catch { toast.error(t('access.copyFailed')); }
            }}>{t('access.copy')}</Button>
            <Button onClick={() => {
              const blob = new Blob([`${t('settings.recoveryCodes')} — LYRA\n\n${(codes ?? []).join('\n')}\n`], { type: 'text/plain' });
              const a = document.createElement('a');
              a.href = URL.createObjectURL(blob);
              a.download = 'lyra-recovery-codes.txt';
              a.click();
              URL.revokeObjectURL(a.href);
            }}>{t('settings.recoveryDownload')}</Button>
          </div>
        </div>
      </Dialog>
      <Dialog open={regen} onOpenChange={setRegen} title={t('settings.recoveryNew')} description={t('settings.recoveryReplaces')}>
        <form className="grid gap-3" onSubmit={async (e) => {
          e.preventDefault();
          const code = String(new FormData(e.currentTarget).get('code'));
          try {
            const r = await api.newRecoveryCodes(code);
            setRegen(false);
            setCodes(r.recovery_codes);
            setMe(await api.me());
          } catch { toast.error(t('auth.badCode')); }
        }}>
          <Field label={t('settings.totpCode')} hint={t('auth.totpOrRecovery')}>
            <Input name="code" inputMode="text" pattern="([0-9]{6}|[0-9A-Za-z]{5}[- ]?[0-9A-Za-z]{5})" maxLength={12}
              required autoFocus autoComplete="one-time-code" className="text-center text-2xl tracking-[.3em]" />
          </Field>
          <Button type="submit" variant="primary">{t('settings.recoveryNew')}</Button>
        </form>
      </Dialog>
      <Dialog open={del} onOpenChange={setDel} title={t('settings.deleteAccount')} description={t('settings.deleteAccountHint')}>
        <form onSubmit={async (e) => { e.preventDefault(); const pw = String(new FormData(e.currentTarget).get('password')); try { await api.deleteAccount(pw); setMe(null); window.location.href = '/login'; } catch (err) { toast.error((err as Error).message); } }} className="grid gap-3">
          <Field label={t('settings.currentPassword')}>
            <Input name="password" type="password" required autoFocus autoComplete="current-password" />
          </Field>
          <Button type="submit" variant="danger">{t('common.delete')}</Button>
        </form>
      </Dialog>
    </div>
  );
}

/** QR code for the otpauth URI — the qrcode library (a proven implementation rather than our own port). */
function QR({ text }: { text: string }) {
  const [src, setSrc] = useState('');
  useEffect(() => { QRCode.toDataURL(text, { margin: 1, width: 220, errorCorrectionLevel: 'M' }).then(setSrc).catch(() => setSrc('')); }, [text]);
  return src ? <img src={src} alt="QR" width={220} height={220} /> : null;
}
