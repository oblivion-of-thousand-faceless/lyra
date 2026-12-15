// Measures in the style of Apple Health: one card per instrument, the last score large, a word for the
// state, a filled trend line with dates at its edges, actions alongside. The history as a list below.
import { useState } from 'react';
import { clsx } from 'clsx';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { Trash2 } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { fmtDate } from '@/lib/format';
import type { Instrument, Measure } from '@/lib/types';
import { Card, Chip, EmptyState } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { TrendChart } from '@/components/ui/Charts';
import { Dialog } from '@/components/ui/Dialog';
import { InstrumentForm, bandTone } from '@/components/domain/Measures';

const MAX: Record<string, number> = { phq9: 27, gad7: 21, wellbeing: 10 };
// Every band, including the quiet one at the bottom. Only the two upper zones were drawn, so the
// region where the data usually sits — and where a person in recovery is heading — was the one stretch
// of the chart with no name on it.
const BANDS: Record<string, { from: number; to: number; tone: string; band: string }[]> = {
  phq9: [{ from: 0, to: 9, tone: 'success', band: 'mild' },
    { from: 10, to: 19, tone: 'warning', band: 'moderate' }, { from: 20, to: 27, tone: 'danger', band: 'severe' }],
  gad7: [{ from: 0, to: 9, tone: 'success', band: 'mild' },
    { from: 10, to: 14, tone: 'warning', band: 'moderate' }, { from: 15, to: 21, tone: 'danger', band: 'severe' }],
  wellbeing: [],
};

const toneOf = (band: string): 'primary' | 'success' | 'warning' | 'danger' => {
  const t = bandTone(band); return t === 'ok' ? 'success' : t === 'warn' ? 'warning' : t === 'danger' ? 'danger' : 'primary';
};

/** An instrument card: score, word, trend. compact drops the buttons, for the overview. */
export function MeasureCard({ code, measures, compact, onRequest, onFill }:
  { code: string; measures: Measure[]; compact?: boolean; onRequest?: () => void; onFill?: () => void }) {
  const { t, lang } = useT();
  const pts = measures.filter((m) => m.instrument === code && m.filled_at && m.score !== null).sort((a, b) => a.filled_at!.localeCompare(b.filled_at!));
  const last = pts[pts.length - 1];
  const prev = pts[pts.length - 2];
  const pending = measures.some((m) => m.instrument === code && !m.filled_at);
  const name = t(`measure.name.${code}`);
  const diff = last && prev ? (last.score ?? 0) - (prev.score ?? 0) : null;
  return (
    <Card className={compact ? 'p-4' : 'p-5'}>
      {/* In the right-hand rail this card is 234px wide and this row wanted 249: the «чекає
          заповнення» chip hung over the card beside it, the date was cut by the edge, and «6 з 27»
          wrapped in the middle of itself. The chip is not part of the header row any more, the
          number keeps its own words together, and both columns may shrink. */}
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <div className="font-display text-[15px] font-bold">{name.startsWith('measure.') ? code.toUpperCase() : name} <span className="font-sans text-[12px] font-medium text-text-3">{code === 'wellbeing' ? '0–10' : code.toUpperCase()}</span></div>
          <div className="mt-1 flex flex-wrap items-baseline gap-x-2 gap-y-1">
            <span className="font-display text-[30px] font-extrabold leading-none tabular-nums">{last ? last.score : '—'}</span>
            {last && <span className="whitespace-nowrap text-[12px] text-text-3">{t('common.of')} {MAX[code]}</span>}
            {last && <Chip tone={bandTone(last.band)}>{t(`measure.band.${last.band}`)}</Chip>}
          </div>
        </div>
        <div className="min-w-0 flex-none text-right text-[12px] text-text-3">
          {last && <div className="whitespace-nowrap">{fmtDate(last.filled_at, lang)}</div>}
          {diff !== null && diff !== 0 && <div className={clsx('whitespace-nowrap', diff < 0 === (code !== 'wellbeing') ? 'text-success' : 'text-warning')}>{diff > 0 ? '+' : ''}{diff} {t('measure.sincePrev')}</div>}
        </div>
      </div>
      {pending && <div className="mt-2"><Chip tone="warn">{t('measure.pending')}</Chip></div>}
      {/* Full size the chart is drawn against the scale, because the severity bands behind it give
          that ceiling meaning. Compact there are no bands, and 9 → 6 on a 0–21 axis is five pixels —
          two mustard hairlines under the numbers that say «-3 від минулого». The axis follows the
          data there, the way the client's own copy of this chart does. */}
      {pts.length > 1
        ? <TrendChart className="mt-3" points={pts.map((m) => ({ x: new Date(m.filled_at!).getTime(), y: m.score!, label: `${fmtDate(m.filled_at, lang)}: ${m.score}` }))}
            max={compact ? Math.max(2, ...pts.map((m) => m.score ?? 0)) * 1.15 : MAX[code]}
            height={compact ? 64 : 110} bands={compact ? undefined : BANDS[code]?.map((b) => ({ ...b, label: t(`measure.band.${b.band}`) }))} tone={last ? toneOf(last.band) : 'primary'} labels={compact ? undefined : [fmtDate(pts[0].filled_at, lang), fmtDate(last.filled_at, lang)]} />
        : <div className="mt-3 text-[13px] text-text-3">{pts.length === 1 ? t('measure.oneSoFar') : t('measure.none')}</div>}
      {!compact && (
        <div className="mt-3 flex flex-wrap gap-2">
          <Button size="sm" variant="secondary" onClick={onRequest}>{t('measure.request')}</Button>
          <Button size="sm" variant="ghost" onClick={onFill}>{t('measure.fillNow')}</Button>
        </div>
      )}
    </Card>
  );
}

export function MeasuresTab({ clientId, measures }: { clientId: number; measures: Measure[] }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const { data: instruments = [] } = useQuery({ queryKey: keys.instruments, queryFn: api.instruments, staleTime: Infinity });
  const [filling, setFilling] = useState<Instrument | null>(null);
  const invalidate = () => { qc.invalidateQueries({ queryKey: ['measures', clientId] }); qc.invalidateQueries({ queryKey: ['client', String(clientId)] }); qc.invalidateQueries({ queryKey: ['today'] }); };
  const request = useMutation({ mutationFn: (code: string) => api.createMeasure(clientId, code), onSuccess: () => { invalidate(); toast.success(t('measure.requested')); } });
  const fill = useMutation({ mutationFn: ({ code, answers }: { code: string; answers: number[] }) => api.createMeasure(clientId, code, answers), onSuccess: () => { invalidate(); setFilling(null); }, onError: (e) => toast.error((e as Error).message) });
  const remove = useMutation({ mutationFn: (id: number) => api.deleteMeasure(id), onSuccess: invalidate });
  const title = (code: string) => instruments.find((i) => i.code === code)?.title[lang] ?? code.toUpperCase();
  const history = [...measures].sort((a, b) => (b.filled_at ?? b.requested_at).localeCompare(a.filled_at ?? a.requested_at));

  return (
    <div className="grid gap-5">
      <div className="grid gap-4 md:grid-cols-3">
        {['phq9', 'gad7', 'wellbeing'].map((code) => (
          <MeasureCard key={code} code={code} measures={measures} onRequest={() => request.mutate(code)} onFill={() => { const i = instruments.find((x) => x.code === code); if (i) setFilling(i); }} />
        ))}
      </div>
      <Card>
        <div className="px-5 pt-5 pb-2 font-display text-[16px] font-bold">{t('measure.history')}</div>
        {history.length ? (
          <div className="divide-y divide-line">
            {history.map((m) => (
              <div key={m.id} className="flex items-center gap-3 px-5 py-3">
                <div className="w-20 flex-none text-[13px] text-text-3">{fmtDate(m.filled_at ?? m.requested_at, lang)}</div>
                <div className="min-w-0 flex-1">
                  <span className="font-semibold">{title(m.instrument)}</span>
                  <span className="ml-2 text-[13px] text-text-3">{m.filled_at ? t(`measure.filledBy_${m.filled_by}`) : t('measure.pending')}</span>
                </div>
                {m.filled_at ? <span className="font-display text-[16px] font-bold tabular-nums">{m.score}</span> : null}
                {m.filled_at && <Chip tone={bandTone(m.band)}>{t(`measure.band.${m.band}`)}</Chip>}
                {m.risk_flag && <Chip tone="danger">{t('measure.riskFlagShort')}</Chip>}
                <Button variant="ghost" size="icon" onClick={() => remove.mutate(m.id)} title={t('common.delete')}><Trash2 size={15} /></Button>
              </div>
            ))}
          </div>
        ) : <EmptyState title={t('measure.none')} />}
      </Card>
      <Dialog open={!!filling} onOpenChange={(o) => !o && setFilling(null)} title={filling?.title[lang] ?? ''} wide>
        {filling && <InstrumentForm inst={filling} lang={lang} busy={fill.isPending} onSubmit={(answers) => fill.mutate({ code: filling.code, answers })} />}
      </Dialog>
    </div>
  );
}
