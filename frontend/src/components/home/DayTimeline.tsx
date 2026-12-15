// "Your day": appointments as a timeline with a "now" marker. The past is muted,
// the future is bright — like the calendar billions of people use.
import { Link, useNavigate } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import { toast } from 'sonner';
import { Play } from 'lucide-react';
import { api } from '@/lib/api';
import { useT } from '@/lib/i18n';
import { fmtDate, fmtTime } from '@/lib/format';
import type { Today } from '@/lib/types';
import { Avatar } from '@/components/ui/Avatar';
import { Button } from '@/components/ui/Button';
import { Card, CardHeader, Chip } from '@/components/ui/Card';

type Row = Today['appointments'][number];

export function DayTimeline({ rows, missing, now }: { rows: Row[]; missing: Today['notes_missing']; now: Date }) {
  const { t, lang } = useT();
  const nav = useNavigate();
  const start = useMutation({
    mutationFn: ({ id }: { id: number; clientId: number }) => api.appointmentToSession(id),
    onSuccess: (r, { clientId }) => nav(`/clients/${clientId}/sessions/${r.session_id}`),
    onError: (e) => toast.error((e as Error).message),
  });
  const isPast = (r: Row) => new Date(r.appointment.ends_at).getTime() <= now.getTime();
  const firstUpcoming = rows.findIndex((r) => !isPast(r));
  const marker = rows.length ? (firstUpcoming < 0 ? rows.length : firstUpcoming) : -1;

  const Marker = () => (
    <div className="grid grid-cols-[56px_1fr] items-center gap-3 py-1">
      <div className="text-right text-[12px] font-semibold text-primary tabular-nums">{fmtTime(now.toISOString(), lang)}</div>
      <div className="flex items-center gap-2"><span className="h-2.5 w-2.5 rounded-full bg-aqua ring-4 ring-[color:var(--primary-soft)]" /><span className="h-px flex-1 bg-primary/60" /><span className="text-[12px] font-semibold text-primary">{t('home.nowMarker')}</span></div>
    </div>
  );

  return (
    <Card>
      <CardHeader title={t('home.day')} sub={rows.length ? t('home.sessionsCount', { count: rows.length }) : undefined}
        action={<Link to="/calendar" className="text-[13px] font-semibold text-primary hover:underline">{t('nav.calendar')} →</Link>} />
      <div className="px-5 pb-4">
        {rows.length ? (
          <div className="flex flex-col">
            {rows.map((r, i) => {
              const a = r.appointment, past = isPast(r), live = !past && new Date(a.starts_at).getTime() <= now.getTime();
              return (
                <div key={a.id}>
                  {marker === i && <Marker />}
                  <div className={`grid grid-cols-[56px_1fr] items-start gap-3 py-2 ${past ? 'opacity-55' : ''}`}>
                    <div className="pt-3 text-right font-display text-[14px] font-bold tabular-nums">{fmtTime(a.starts_at, lang)}</div>
                    <div className={`flex flex-wrap items-center gap-3 rounded-[14px] px-3 py-2.5 ${live ? 'bg-primary-soft' : 'bg-panel-2'}`}>
                      <Avatar name={a.client_name} size="md" />
                      {/* a real basis, not `flex-1` from zero: with a `whitespace-nowrap` chip on the
                          same line «Марія» was truncated to «Ma…» on a phone and the hour below it
                          wrapped into four lines with the separator alone on one of them */}
                      <div className="min-w-0 flex-1 basis-40">
                        <Link to={`/clients/${a.client_id}`} className="block truncate font-semibold hover:text-primary">{a.client_name}</Link>
                        <div className="whitespace-nowrap text-[13px] text-text-3">{fmtTime(a.starts_at, lang)}–{fmtTime(a.ends_at, lang)}{a.kind ? ` · ${t(`cal.kind.${a.kind}`)}` : ''}</div>
                      </div>
                      <div className="flex flex-wrap gap-1.5">
                        <Chip tone={r.note_status === 'written' ? 'ok' : r.note_status === 'empty' ? 'warn' : 'neutral'}>{t('home.note')}: {t(`home.note.${r.note_status}`)}</Chip>
                        {r.paid !== null && <Chip tone={r.paid ? 'ok' : 'warn'}>{t('home.paid')}: {r.paid ? t('common.yes') : t('common.no')}</Chip>}
                      </div>
                      {a.session_id
                        ? <Button size="sm" onClick={() => nav(`/clients/${a.client_id}/sessions/${a.session_id}`)}>{t('today.openSession')}</Button>
                        : !past && <Button size="sm" variant="accent" onClick={() => start.mutate({ id: a.id, clientId: a.client_id })}><Play size={14} />{t('today.startSession')}</Button>}
                    </div>
                  </div>
                </div>
              );
            })}
            {marker === rows.length && <Marker />}
          </div>
        ) : (
          <div className="rounded-[14px] bg-panel-2 px-4 py-6 text-center text-text-2">{t('home.free')}</div>
        )}
        {missing.total > 0 && (
          <div className="mt-3 border-t border-line pt-3 text-[13px] text-text-3">
            <span className="font-semibold text-text-2">{t('home.notesMissingOlder')}:</span>{' '}
            {missing.items.slice(0, 4).map((s, i) => (
              <span key={s.session_id}>{i > 0 ? ', ' : ''}<Link to={`/clients/${s.client_id}/sessions/${s.session_id}`} className="text-text-2 hover:text-primary hover:underline">{s.client_name} · {fmtDate(s.held_on, lang)}</Link></span>
            ))}
            {missing.total > 4 ? ` · ${t('feed.more', { count: missing.total - 4 })}` : ''}
          </div>
        )}
      </div>
    </Card>
  );
}
