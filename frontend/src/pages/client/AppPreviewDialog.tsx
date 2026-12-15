/**
 * What the client will see.
 *
 * A therapist deciding whether to connect an app had one sentence of description and nothing else —
 * no screens, no idea what the first day looks like, no way to open it themselves. They were
 * prescribing a twenty-one-day behavioural intervention to somebody in therapy, blind.
 *
 * The frame is a real space with a real past in it, served through LYRA's own origin exactly as the
 * client's will be, and read-only: the server refuses every verb but GET, and the app draws itself
 * without anything to press. Closing the dialog closes the space.
 */
import { useEffect, useRef, useState } from 'react';
import { api } from '@/lib/api';
import { useT } from '@/lib/i18n';
import { Dialog } from '@/components/ui/Dialog';
import { Button } from '@/components/ui/Button';

export function AppPreviewDialog({ code, appName, open, onOpenChange }:
  { code: string; appName: string; open: boolean; onOpenChange: (o: boolean) => void }) {
  const { t, lang } = useT();
  const [state, setState] = useState<'loading' | 'ready' | 'failed'>('loading');
  const opened = useRef(false);

  useEffect(() => {
    if (!open) return;
    let alive = true;
    setState('loading');
    // `opened` is set before the state, and outside the `alive` check on purpose: the server has made
    // the space by the time this resolves, so closing the dialog while the request was still in
    // flight used to leave it open with nothing pointing at it
    api.openAppPreview(code)
      .then(() => { opened.current = true; if (alive) setState('ready'); })
      .catch(() => { if (alive) setState('failed'); });
    return () => { alive = false; };
  }, [open, code]);

  // the space is thrown away with the dialog; a therapist's demonstration must not outlive their look at it
  useEffect(() => () => { if (opened.current) { opened.current = false; void api.closeAppPreview(code).catch(() => {}); } }, [code]);

  const src = `/api/apps/${code}/preview/view/?embed=1&preview=1&host=${encodeURIComponent(window.location.origin)}&lang=${lang}`;

  return (
    <Dialog open={open} onOpenChange={onOpenChange} title={t('apps.previewTitle', { app: appName })}
      description={t('apps.previewSub')} wide>
      <div className="grid gap-3">
        {state === 'loading' && <div className="h-[420px] animate-pulse rounded-inner bg-panel-2" />}
        {state === 'failed' && (
          <div className="rounded-inner bg-warning-soft px-4 py-3 text-[14px] font-semibold text-warning">
            {t('apps.previewFailed')}
          </div>
        )}
        {state === 'ready' && (
          <iframe src={src} title={appName} className="block h-[60vh] w-full rounded-inner border border-line bg-panel" />
        )}
        <Button variant="secondary" onClick={() => onOpenChange(false)}>{t('common.close')}</Button>
      </div>
    </Dialog>
  );
}
