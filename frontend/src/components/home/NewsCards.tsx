// "Psychology today": a row of cards you swipe through, as in Apple News. A card opens
// the summary inside the product; the source is a separate action for those who want to go deeper.
import { useState } from 'react';
import { ExternalLink, Newspaper } from 'lucide-react';
import { useT } from '@/lib/i18n';
import { fmtDate, fmtRelativeDay } from '@/lib/format';
import type { NewsRow } from '@/lib/types';
import { Card, CardHeader, EmptyState } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { Sheet } from '@/components/ui/Sheet';

function summaryOf(n: NewsRow, lang: string): string {
  const s = (lang === 'uk' ? n.summary_uk : n.summary_en).trim();
  return s.length > 20 && s !== n.title ? s : '';
}

export function NewsCards({ news }: { news: NewsRow[] }) {
  const { t, lang } = useT();
  const [open, setOpen] = useState<NewsRow | null>(null);
  return (
    <Card>
      <CardHeader title={t('home.news')} sub={news.length ? t('home.newsCount', { count: news.length }) : undefined} />
      {news.length ? (
        <div className="scroll-x no-scrollbar flex snap-x gap-3 px-5 pb-5">
          {news.map((n) => {
            const sum = summaryOf(n, lang);
            return (
              <button key={n.id} type="button" onClick={() => setOpen(n)}
                className="group flex w-[260px] flex-none snap-start flex-col gap-2 rounded-[14px] bg-panel-2 p-4 text-left outline-none transition-colors hover:bg-panel-3 focus-visible:ring-2 focus-visible:ring-primary">
                <div className="flex items-center justify-between text-[12px] font-semibold text-text-3">
                  <span className="truncate">{n.source}</span><span className="whitespace-nowrap pl-2">{fmtRelativeDay(n.published_at, lang, t)}</span>
                </div>
                <div className="font-display text-[15px] font-bold leading-snug line-clamp-3 group-hover:text-primary">{n.title}</div>
                {sum && <p className="m-0 text-[13px] leading-relaxed text-text-2 line-clamp-3">{sum}</p>}
                <span className="mt-auto text-[12px] font-semibold text-primary">{t('home.newsOpen')} →</span>
              </button>
            );
          })}
        </div>
      ) : <EmptyState icon={<Newspaper />} title={t('home.newsEmpty')} className="py-8" />}

      <Sheet open={!!open} onOpenChange={(o) => !o && setOpen(null)} title={open?.title ?? ''}
        header={open && (
          <div className="px-6 pb-5 pt-7" style={{ background: 'var(--hero-grad)' }}>
            <div className="text-[13px] font-semibold text-text-2">{open.source} · {fmtDate(open.published_at, lang, 'd MMMM yyyy')}</div>
            <h2 className="m-0 mt-2 font-display text-[22px] font-extrabold leading-tight">{open.title}</h2>
          </div>
        )}
        footer={open && (
          <a href={open.url} target="_blank" rel="noreferrer">
            <Button variant="primary" className="w-full shadow-[var(--shadow-cta)]"><ExternalLink size={16} />{t('home.newsSource')}</Button>
          </a>
        )}>
        {open && (
          <div className="px-6 py-6">
            <div className="mb-2 text-[13px] font-semibold text-text-2">{t('home.newsSummary')}</div>
            <p className="m-0 text-[16px] leading-relaxed">{summaryOf(open, lang) || t('home.newsNoSummary')}</p>
            {lang === 'uk' && summaryOf(open, 'en') && summaryOf(open, 'en') !== summaryOf(open, 'uk') && (
              <p className="m-0 mt-4 text-[14px] leading-relaxed text-text-3">{summaryOf(open, 'en')}</p>
            )}
          </div>
        )}
      </Sheet>
    </Card>
  );
}
