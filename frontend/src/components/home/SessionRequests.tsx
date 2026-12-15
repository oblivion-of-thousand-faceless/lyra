// A client has asked for a different time.
//
// The client's portal can now move a meeting inside the practice's window and ask about one outside
// it. An ask that nobody sees is worse than no ask at all — the person is left waiting on a screen
// that told them someone would answer — so it lands on the day screen, next to the unread messages,
// where a therapist looks first. Two buttons: accepting applies it to the calendar, declining leaves
// the calendar alone. Both close the request; neither writes a message, because a scheduling decision
// is not a therapy conversation.
import { useEffect, useRef, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { api } from '@/lib/api';
import { useT } from '@/lib/i18n';
import { fmtDateTime } from '@/lib/format';
import { Card, CardHeader } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { Avatar } from '@/components/ui/Avatar';
import { toast } from 'sonner';

import type { SessionChange, SessionRequest } from '@/lib/types';

/**
 * What the practice's own policy already answered. Not a decision to make — a thing to know, because
 * otherwise the calendar moves under the therapist and the first they hear of it is the empty hour.
 */
export function SessionChanges({ rows, total }: { rows: SessionChange[]; total?: number }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  // One «Зрозуміло» marked every listed change seen at once and for good: this is the only place a
  // therapist learns their calendar moved under them, and a mis-click took the lot with no way back.
  // So each row is dismissed on its own, and the dismissal has the same eight seconds and the same
  // «Повернути» the contract gives a single check-in number.
  const [dropped, setDropped] = useState<number[]>([]);
  const timer = useRef(0);
  const seen = useMutation({
    mutationFn: (ids: number[]) => api.changesSeen(ids),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['today'] }),
  });
  useEffect(() => () => window.clearTimeout(timer.current), []);
  const dismiss = (ids: number[]) => {
    window.clearTimeout(timer.current);
    setDropped((d) => [...new Set([...d, ...ids])]);
    timer.current = window.setTimeout(() => {
      setDropped((d) => { if (d.length) seen.mutate(d); return []; });
    }, 8000);
  };
  const undo = () => { window.clearTimeout(timer.current); setDropped([]); };

  const shown = rows.filter((r) => !dropped.includes(r.id));
  if (!rows.length) return null;
  return (
    <Card>
      <CardHeader title={t('changes.title')} sub={total && total > rows.length ? t('changes.more', { count: total - rows.length }) : String(shown.length)}
        action={shown.length > 1
          ? <Button variant="ghost" onClick={() => dismiss(shown.map((r) => r.id))} loading={seen.isPending}>{t('changes.seenAll')}</Button>
          : undefined} />
      {dropped.length > 0 && (
        <div role="status" className="mx-5 mb-2 flex items-center gap-3 rounded-inner bg-panel-2 px-3 py-2 text-[14px]">
          <span className="min-w-0 flex-1">{t('changes.dismissed', { count: dropped.length })}</span>
          <button type="button" autoFocus onClick={undo}
            className="flex-none pill px-3 py-1 text-[13px] font-semibold text-primary hover:bg-panel">{t('portal.undo')}</button>
        </div>
      )}
      <div className="divide-y divide-line">
        {shown.map((r) => (
          <div key={r.id} className="flex items-center gap-3 px-5 py-3">
            <Avatar name={r.client_name} size="sm" />
            <div className="min-w-0 flex-1">
              <div className="truncate font-semibold">{r.client_name}</div>
              <div className="text-[13px] text-text-2">
                {r.kind === 'cancel'
                  ? t('changes.cancelled', { was: fmtDateTime(r.was, lang) })
                  : t('changes.moved', { was: fmtDateTime(r.was, lang), now: fmtDateTime(r.now ?? '', lang) })}
              </div>
            </div>
            <Button size="sm" variant="ghost" onClick={() => dismiss([r.id])}>{t('changes.seen')}</Button>
          </div>
        ))}
      </div>
    </Card>
  );
}

export function SessionRequests({ rows }: { rows: SessionRequest[] }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const decide = useMutation({
    mutationFn: ({ id, how }: { id: number; how: 'accept' | 'decline' }) => api.decideRequest(id, how),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['today'] });
      qc.invalidateQueries({ queryKey: ['appointments'] });
    },
    // the meeting moved after the client asked: the request is about something that no longer exists
    onError: () => toast.error(t('requests.stale')),
  });

  if (!rows.length) return null;
  return (
    <Card>
      <CardHeader title={t('requests.title')} sub={String(rows.length)} />
      <div className="divide-y divide-line">
        {rows.map((r) => (
          <div key={r.id} className="flex flex-wrap items-center gap-x-3 gap-y-2 px-5 py-3.5">
            <Avatar name={r.client_name} size="sm" />
            <div className="min-w-0 flex-1">
              <div className="truncate font-semibold">{r.client_name}</div>
              <div className="text-[13px] text-text-2">
                {r.kind === 'cancel'
                  ? t('requests.cancel', { was: fmtDateTime(r.seen_starts_at, lang) })
                  : t('requests.move', { was: fmtDateTime(r.seen_starts_at, lang), now: fmtDateTime(r.proposed_at ?? '', lang) })}
              </div>
              {r.note && <div className="mt-0.5 text-[13px] italic text-text-3">«{r.note}»</div>}
            </div>
            <div className="flex flex-none gap-2">
              <Button variant="primary" loading={decide.isPending} onClick={() => decide.mutate({ id: r.id, how: 'accept' })}>
                {t('requests.accept')}
              </Button>
              <Button variant="ghost" onClick={() => decide.mutate({ id: r.id, how: 'decline' })}>
                {t('requests.decline')}
              </Button>
            </div>
          </div>
        ))}
      </div>
    </Card>
  );
}
