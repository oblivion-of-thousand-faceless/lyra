// One question before something that cannot be taken back.
//
// The product already asked it for a session and for a client, and did not for a file or for a block of
// sessions somebody paid for: one click on a 36px bin and a signed consent scan was gone from the list
// and from the server, with no dialog, no toast and nothing to undo. A scan is the one thing here that
// cannot be re-typed. The contract sizes the way back to what the thing costs — «more, not less».
import { Dialog } from './Dialog';
import { Button } from './Button';
import { useT } from '@/lib/i18n';

export function Confirm({ open, onOpenChange, title, detail, confirmLabel, onConfirm, busy }:
  { open: boolean; onOpenChange: (o: boolean) => void; title: string; detail?: string;
    confirmLabel?: string; onConfirm: () => void; busy?: boolean }) {
  const { t } = useT();
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title={title} description={detail}
      footer={<>
        <Button variant="ghost" onClick={() => onOpenChange(false)}>{t('common.cancel')}</Button>
        <Button variant="danger" loading={busy} onClick={() => { onConfirm(); onOpenChange(false); }}>
          {confirmLabel ?? t('common.delete')}
        </Button>
      </>}>
      <div className="sr-only">{title}</div>
    </Dialog>
  );
}
