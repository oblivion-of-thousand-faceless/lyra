// One person, several therapists.
//
// A card belongs to a therapist — that is the invariant that keeps two practices two practices, and
// nothing here weakens it. What it adds is the person: three cards can say they are the same human
// being, and then this browser can move between them.
//
// Linking is proved by a six-digit code shown inside the other card's own session, never by pasting a
// magic link. A link lives in a mailbox and in browser history; having two of them proves possession
// of one mailbox, not that one person is behind both. And because the server never hands one card's
// token to another, the browser keeps the links it has been opened with — which is exactly the set of
// cards this device is entitled to.
import { useCallback, useEffect, useState } from 'react';
import { clsx } from 'clsx';
import { useT } from '../lib/i18n';
import { Button } from '../components/ui/Button';
import { Dialog } from '../components/ui/Dialog';
import { Field, Input } from '../components/ui/Field';
import { Avatar } from '../components/ui/Avatar';
import { call, token } from './api';

const KEY = 'portal.cards';

export type Card = { clientId: number; token: string; therapist: string };
export type People = {
  me: { client_id: number; therapist: string };
  linked: boolean;
  others: { client_id: number; therapist: string; unread: number; live: boolean; closed: boolean }[];
};

export function readCards(): Card[] {
  try { return JSON.parse(localStorage.getItem(KEY) || '[]'); } catch { return []; }
}

/** Every portal this browser has been opened with is remembered, so a person can step between them. */
export function rememberCard(card: Card) {
  const rest = readCards().filter((c) => c.clientId !== card.clientId);
  try { localStorage.setItem(KEY, JSON.stringify([...rest, card])); } catch { /* private mode */ }
}

export function forgetCard(clientId: number) {
  try { localStorage.setItem(KEY, JSON.stringify(readCards().filter((c) => c.clientId !== clientId))); } catch { /* ignore */ }
}

export function usePeople(clientId: number | undefined, therapist: string | undefined) {
  const [people, setPeople] = useState<People | null>(null);
  const load = useCallback(async () => {
    try { setPeople(await call<People>('GET', '/people')); } catch { /* one card, then */ }
  }, []);
  useEffect(() => {
    if (!clientId || !therapist) return;
    rememberCard({ clientId, token, therapist });
    load();
  }, [clientId, therapist, load]);
  return { people, reload: load };
}

/**
 * The switcher and the place where a second therapist is added. It is a screen's worth of decisions,
 * so it is a dialog rather than a row in a menu: "Мої терапевти" is a thing you do, not a setting.
 */
export function PeopleDialog({ open, onClose, people, reload }: {
  open: boolean; onClose: () => void; people: People | null; reload: () => void;
}) {
  const { t } = useT();
  const [code, setCode] = useState('');
  const [mine, setMine] = useState<{ code: string; expires_at: string } | null>(null);
  const [busy, setBusy] = useState(false);
  const [bad, setBad] = useState('');
  const [unlinking, setUnlinking] = useState(false);
  const cards = readCards();

  const askCode = async () => {
    setBusy(true); setBad('');
    try { setMine(await call('POST', '/people/code')); } catch { setBad(t('people.failed')); }
    setBusy(false);
  };
  const join = async () => {
    setBusy(true); setBad('');
    try { await call('POST', '/people/merge', { code: code.trim() }); setCode(''); reload(); }
    catch { setBad(t('people.badCode')); }
    setBusy(false);
  };

  return (
    <Dialog open={open} onOpenChange={(o) => !o && onClose()} title={t('people.title')}>
      <div className="stack">
        {people && (
          <div className="grid gap-1.5">
            <Row therapist={people.me.therapist} here />
            {people.others.map((o) => {
              const card = cards.find((c) => c.clientId === o.client_id);
              // two therapists can share a name, and two cards with one therapist certainly do: the
              // row says which is which, and an unopenable one says why rather than looking dead
              const twin = people.others.some((x) => x !== o && x.therapist === o.therapist)
                || people.me.therapist === o.therapist;
              return (
                <Row key={o.client_id} therapist={o.therapist} unread={o.unread}
                  note={twin ? t('people.card', { id: o.client_id }) : undefined}
                  hint={card ? undefined : t('people.openItsLink')}
                  ended={!o.live || o.closed}
                  onOpen={card ? () => { location.href = `/c/${encodeURIComponent(card.token)}`; } : undefined} />
              );
            })}
          </div>
        )}

        <div className="border-t border-line pt-3">
          <div className="text-[13px] font-semibold">{t('people.add')}</div>
          <p className="mb-3 mt-1 text-[13px] text-text-3">{t('people.addHow')}</p>

          <div className="grid gap-2">
            <Field label={t('people.enterCode')}>
              <div className="flex gap-2">
                {/* the code is eight base32 characters, shown in two groups; it is typed in whatever
                    case, with or without the dash, and the field puts it back together */}
                <Input value={code}
                  onChange={(e) => {
                    const raw = e.target.value.toUpperCase().replace(/[^0-9A-HJKMNP-TV-Z]/g, '').slice(0, 8);
                    setCode(raw.length > 4 ? `${raw.slice(0, 4)}-${raw.slice(4)}` : raw);
                  }}
                  inputMode="text" autoCapitalize="characters" autoComplete="off" spellCheck={false}
                  placeholder="XXXX-XXXX" className="font-display text-[18px] uppercase tracking-[.2em]" />
                <Button variant="primary" onClick={join} loading={busy}
                  disabled={code.replace('-', '').length !== 8}>{t('people.join')}</Button>
              </div>
            </Field>
            {bad && <div className="text-[13px] font-semibold text-danger">{bad}</div>}

            <div className="surface-2 bg-panel-2 px-3 py-2.5">
              <div className="flex items-center justify-between gap-3">
                <span className="text-[13px] text-text-2">{t('people.myCode')}</span>
                {mine
                  ? <span className="font-display text-[20px] font-extrabold tracking-[.25em] tabular-nums">{mine.code}</span>
                  : <Button size="sm" onClick={askCode} loading={busy}>{t('people.showCode')}</Button>}
              </div>
              {mine && <div className="mt-1 text-[12px] text-text-3">{t('people.codeTtl')}</div>}
            </div>
          </div>
        </div>

        {/* getting back in needs a fresh code from the *other* portal's session, which a person may
            no longer be able to open — so this one asks first, and says what it costs */}
        {people?.linked && (unlinking ? (
          <div className="grid gap-2 surface-2 bg-danger-soft px-3 py-2.5">
            <span className="text-[13px] text-text-2">{t('people.unlinkSure')}</span>
            <span className="flex gap-2">
              <Button variant="danger" size="sm" loading={busy}
                onClick={async () => { setBusy(true); try { await call('DELETE', '/people/me'); await reload(); } finally { setBusy(false); setUnlinking(false); } }}>
                {t('people.unlink')}
              </Button>
              <Button size="sm" onClick={() => setUnlinking(false)}>{t('common.cancel')}</Button>
            </span>
          </div>
        ) : (
          <button type="button" onClick={() => setUnlinking(true)}
            className="justify-self-start text-[13px] font-semibold text-text-3 hover:text-danger">
            {t('people.unlink')}
          </button>
        ))}
      </div>
    </Dialog>
  );
}

function Row({ therapist, here, unread, ended, note, hint, onOpen }: {
  therapist: string; here?: boolean; unread?: number; ended?: boolean;
  note?: string; hint?: string; onOpen?: () => void;
}) {
  const { t } = useT();
  const inner = (
    <>
      <Avatar name={therapist} size="sm" />
      <span className="min-w-0 flex-1 text-left">
        <span className="block truncate text-[14px] font-semibold">{therapist}</span>
        {(note || hint) && <span className="block truncate text-[12px] font-normal text-text-3">{hint ?? note}</span>}
      </span>
      {!!unread && unread > 0 && <span className="pill bg-primary px-1.5 text-[11px] font-bold leading-5 text-on-primary">{unread}</span>}
      {here && <span className="text-[12px] text-text-3">{t('people.here')}</span>}
      {ended && !here && <span className="text-[12px] text-text-3">{t('people.ended')}</span>}
      {onOpen && <span aria-hidden className="text-text-3">→</span>}
    </>
  );
  const cls = clsx('surface-2 flex items-center gap-2.5 px-3 py-2.5', here ? 'bg-primary-soft' : 'bg-panel-2');
  return onOpen
    ? <button type="button" onClick={onOpen} className={clsx(cls, 'w-full transition-colors hover:bg-panel-3')}>{inner}</button>
    : <div className={cls}>{inner}</div>;
}
