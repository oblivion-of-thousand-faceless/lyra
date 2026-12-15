// The archive of a finished therapy. It opens on a deliberate tap and never announces itself: no badge,
// no preview on the home screen, no anniversaries. What comes first is the therapist's own words and the
// plan for a hard day — not a chart of symptoms, which without a clinician beside it is a verdict, not
// information (research 9.5). Everything else is a quiet list the person may open if they want to.
import { useState } from 'react';
import { IconChevron, IconDownload } from '../components/icons/Icons';
import { clsx } from 'clsx';
import { useT } from '../lib/i18n';
import { fmtDate } from '../lib/format';
import { Card, CardHeader } from '../components/ui/Card';
import { ChatThread } from '../components/domain/Chat';
import { JournalEntryView } from '../components/domain/Journal';
import { base, usePortal } from './api';
import type { Message } from '../lib/types';

function Fold({ title, count, children }: { title: string; count?: number; children: React.ReactNode }) {
  const [open, setOpen] = useState(false);
  return (
    <Card className="overflow-hidden p-0">
      <button onClick={() => setOpen((o) => !o)} aria-expanded={open}
        className="flex w-full items-center gap-3 px-5 py-4 text-left transition-colors hover:bg-panel-2">
        <span className="min-w-0 flex-1 font-display text-[16px] font-bold">{title}</span>
        {count != null && <span className="flex-none text-[13px] text-text-3">{count}</span>}
        <IconChevron size={18} className={clsx('flex-none text-text-3 transition-transform', open && 'rotate-180')} />
      </button>
      {open && <div className="border-t border-line">{children}</div>}
    </Card>
  );
}

export function ArchiveTab({ rows }: { rows: Message[] }) {
  const { t, lang } = useT();
  const { data } = usePortal();
  const closed = data.closed!;
  const done = data.homework.filter((h) => h.done_at);

  return (
    <div className="grid gap-4">
      <section className="surface pad">
        <h1 className="m-0 font-display text-[22px] font-extrabold leading-tight sm:text-[26px]">{t('portal.archive.title')}</h1>
        <p className="mb-0 mt-1 text-[14px] text-text-2">{t('portal.archive.sub', { date: fmtDate(closed.at, lang, 'd MMMM yyyy') })}</p>
      </section>

      <a href={`${base}/export`} download
        // in a grid `self-start` is the block axis: the button stayed the width of the whole column and
        // read as an empty card. `justify-self` is the one that makes it the width of its words.
        className="flex h-11 w-full items-center justify-center gap-2 pill border border-line-strong text-[15px] font-semibold transition-colors hover:bg-panel-2 sm:w-auto sm:justify-self-start sm:px-6">
        <IconDownload size={16} />{t('portal.export')}
      </a>

      {closed.note && (
        <Card className="pad">
          <div className="text-[13px] font-semibold text-text-3">{t('portal.archive.note')}</div>
          <p className="mb-0 mt-2 whitespace-pre-wrap text-[16px] leading-relaxed">{closed.note}</p>
          <div className="mt-3 text-[13px] text-text-3">{data.therapist_name}</div>
        </Card>
      )}

      {closed.plan && (
        <Card className="pad">
          <div className="text-[13px] font-semibold text-text-3">{t('portal.archive.plan')}</div>
          <p className="mb-0 mt-2 whitespace-pre-wrap text-[16px] leading-relaxed">{closed.plan}</p>
        </Card>
      )}

      {rows.length > 0 && (
        <Fold title={t('portal.tab.chat')} count={rows.length}>
          <ChatThread rows={rows} me="client" readOnly empty={t('portal.messagesEmpty')} className="h-[420px]" onSend={async () => {}} />
        </Fold>
      )}

      {done.length > 0 && (
        <Fold title={t('portal.done')} count={done.length}>
          <div className="divide-y divide-line">
            {done.map((h) => (
              <div key={h.id} className="pad-row">
                <div className="text-[14px] text-text-2">{h.text}</div>
                {h.reflection && <div className="mt-0.5 text-[14px] italic text-text-3">«{h.reflection}»</div>}
              </div>
            ))}
          </div>
        </Fold>
      )}

      {data.journal.length > 0 && (
        <Fold title={t('portal.journal')} count={data.journal.length}>
          <div className="divide-y divide-line">
            {data.journal.map((e) => <JournalEntryView key={e.id} e={e} lang={lang} />)}
          </div>
        </Fold>
      )}

      {data.documents.length > 0 && (
        <Card>
          <CardHeader title={t('portal.files')} sub={String(data.documents.length)} />
          <div className="divide-y divide-line">
            {data.documents.map((d) => (
              <a key={d.id} href={`${window.location.pathname.replace('/c/', '/api/portal/')}/documents/${d.id}`}
                className="pad-row flex items-center gap-3 transition-colors hover:bg-panel-2">
                <span className="min-w-0 flex-1 truncate font-medium">{d.filename}</span>
                <span className="flex-none text-[12px] text-text-3">{(d.size / 1024).toFixed(0)} KB</span>
              </a>
            ))}
          </div>
        </Card>
      )}
    </div>
  );
}
