// Sign in / sign up / password reset / 2FA. One page, four modes.
import { useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { toast } from 'sonner';
import { api, ApiError } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { useT } from '@/lib/i18n';
import { Button } from '@/components/ui/Button';
import { Field, Input } from '@/components/ui/Field';
import { clsx } from 'clsx';

type Mode = 'login' | 'register' | 'forgot' | 'reset';

export function AuthPage({ mode }: { mode: Mode }) {
  const { t, lang, setLang } = useT();
  const { setMe } = useAuth();
  const nav = useNavigate();
  const loc = useLocation();
  const { token } = useParams();
  const [busy, setBusy] = useState(false);
  const [totp, setTotp] = useState(false);
  const [sent, setSent] = useState(false);
  const from = (loc.state as { from?: string } | null)?.from || '/';

  const fail = (err: unknown) => {
    const e = err as ApiError;
    const msg = e.status === 401 ? t(totp ? 'auth.badCode' : 'auth.badCredentials')
      : e.status === 409 ? t('auth.emailTaken') : e.status === 429 ? t('auth.tooMany')
      : e.status === 422 && mode === 'reset' ? t('auth.resetInvalid') : e.message;
    toast.error(msg);
  };

  const submit = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const data = Object.fromEntries(new FormData(e.currentTarget).entries()) as Record<string, string>;
    setBusy(true);
    try {
      if (mode === 'login' && totp) {
        setMe(await api.totpVerify(data.code));
        nav(from, { replace: true });
      } else if (mode === 'login') {
        const r = await api.login(data.email, data.password);
        if (r.totp_required) { setTotp(true); return; }
        setMe(r);
        nav(from, { replace: true });
      } else if (mode === 'register') {
        setMe(await api.register({ email: data.email, password: data.password, name: data.name, lang }));
        nav('/', { replace: true });
      } else if (mode === 'forgot') {
        await api.forgot(data.email);
        setSent(true);
      } else if (mode === 'reset') {
        await api.reset(token!, data.password);
        toast.success(t('auth.resetDone'));
        nav('/login', { replace: true });
      }
    } catch (err) { fail(err); } finally { setBusy(false); }
  };

  const title = mode === 'login' ? (totp ? t('auth.totpTitle') : t('auth.loginTitle')) : mode === 'register' ? t('auth.registerTitle') : mode === 'forgot' ? t('auth.forgotTitle') : t('auth.resetTitle');

  return (
    <div className="min-h-dvh">
      <div className="mx-auto flex max-w-md flex-col px-4 pt-10 pb-16">
        <div className="mb-8 flex items-center justify-between">
          <div className="flex items-center gap-2 text-brand"><img src="/icons/icon.svg" alt="" className="h-9 w-9 rounded-xl" /><span className="text-xl font-bold tracking-[.14em]">LYRA</span></div>
          <div className="flex rounded-full border border-line-strong p-0.5 text-[11px] font-semibold">
            {(['uk', 'en'] as const).map((l) => (
              <button key={l} onClick={() => setLang(l)} className={clsx('rounded-full px-2 py-0.5', lang === l ? 'bg-cta text-cta-ink' : 'text-text-3')}>{l.toUpperCase()}</button>
            ))}
          </div>
        </div>
        <div className="surface slide-up p-6">
          <h1 className="m-0 text-2xl font-bold">{title}</h1>
          <p className="mt-1 mb-5 text-sm text-text-3">{mode === 'login' && totp ? t('auth.totpHint') : mode === 'forgot' ? t('auth.forgotHint') : t('auth.tagline')}</p>
          {sent ? (
            <p className="text-sm">{t('auth.forgotSent')} <Link to="/login" className="font-semibold text-primary">{t('auth.login')}</Link></p>
          ) : (
            <form onSubmit={submit} className="grid gap-4" autoComplete="on">
              {mode === 'register' && <Field label={t('auth.name')}><Input name="name" autoComplete="name" maxLength={200} autoFocus /></Field>}
              {(mode === 'login' && !totp || mode === 'register' || mode === 'forgot') && (
                <Field label={t('auth.email')}><Input name="email" type="email" required autoComplete="email" autoFocus={mode !== 'register'} /></Field>
              )}
              {(mode === 'login' && !totp || mode === 'register' || mode === 'reset') && (
                <Field label={t('auth.password')} hint={mode !== 'login' ? t('auth.passwordHint') : undefined}>
                  <Input name="password" type="password" required minLength={mode === 'login' ? 1 : 10} autoComplete={mode === 'login' ? 'current-password' : 'new-password'} autoFocus={mode === 'reset'} />
                </Field>
              )}
              {/* six digits from the app, or one line off the sheet of recovery codes — the field accepts
                  both, because the second is what a person reaches for when the phone is gone */}
              {mode === 'login' && totp && (
                <Field label={t('auth.totpTitle')} hint={t('auth.totpOrRecovery')}>
                  <Input name="code" inputMode="text" pattern="([0-9]{6}|[0-9A-Za-z]{5}[- ]?[0-9A-Za-z]{5})" maxLength={12}
                    required autoFocus autoComplete="one-time-code" className="text-center text-2xl tracking-[.3em]" />
                </Field>
              )}
              <Button type="submit" variant="primary" size="lg" loading={busy} className="mt-1">
                {mode === 'login' ? (totp ? t('auth.totpVerify') : t('auth.login')) : mode === 'register' ? t('auth.register') : mode === 'forgot' ? t('auth.send') : t('common.save')}
              </Button>
            </form>
          )}
          {!sent && (
            <div className="mt-5 flex flex-wrap justify-between gap-2 text-sm text-text-2">
              {mode === 'login' && <><Link to="/forgot" className="text-primary font-semibold">{t('auth.forgot')}</Link><span>{t('auth.noAccount')} <Link to="/register" className="text-primary font-semibold">{t('auth.register')}</Link></span></>}
              {mode !== 'login' && <span>{t('auth.haveAccount')} <Link to="/login" className="text-primary font-semibold">{t('auth.login')}</Link></span>}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
