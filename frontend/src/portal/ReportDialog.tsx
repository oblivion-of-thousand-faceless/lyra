// Telling the people who build this that something is wrong.
//
// Taras looked for this under "Підтримка" and found a crisis plan instead — two completely different
// relationships sharing one word. They are separate now: help when it is hard is a corner of the
// shell, and this is a line in the menu where a person changes things about the app itself. It does
// not go to the therapist: a complaint about a button has no business arriving in a therapy
// conversation, and nobody should have to weigh whether it will be read as being about them.
import { useState } from 'react';
import { useT } from '../lib/i18n';
import { Dialog } from '../components/ui/Dialog';
import { Button } from '../components/ui/Button';
import { Field, Textarea } from '../components/ui/Field';
import { call } from './api';

export function ReportDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { t } = useT();
  const [body, setBody] = useState('');
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState(false);

  const send = async () => {
    if (!body.trim()) return;
    setBusy(true);
    try {
      await call('POST', '/feedback', { body, page: location.hash.replace('#', '') || 'today' });
      setSent(true);
      setBody('');
    } catch { /* the text stays in the field: losing what someone wrote is the worst answer here */ }
    setBusy(false);
  };

  return (
    <Dialog open={open} onOpenChange={(o) => { if (!o) { onClose(); setSent(false); } }}
      title={t('portal.report')} description={t('portal.reportHint')}>
      {sent ? (
        <div className="grid gap-3">
          <p className="m-0 text-[15px]">{t('portal.reportThanks')}</p>
          <Button variant="primary" size="lg" onClick={() => { onClose(); setSent(false); }}>{t('common.close')}</Button>
        </div>
      ) : (
        <form className="grid gap-3" onSubmit={(e) => { e.preventDefault(); send(); }}>
          {/* a placeholder disappears the moment somebody types, taking the only label with it */}
          <Field label={t('portal.reportPlaceholder')}>
            <Textarea rows={4} value={body} onChange={(e) => setBody(e.target.value)} autoFocus />
          </Field>
          <Button type="submit" variant="primary" size="lg" loading={busy} disabled={!body.trim()}>{t('portal.reportSend')}</Button>
        </form>
      )}
    </Dialog>
  );
}
