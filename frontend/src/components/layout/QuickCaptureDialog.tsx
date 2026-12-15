import { Dialog } from '@/components/ui/Dialog';
import { QuickCapture } from '@/components/domain/QuickCapture';
import { useT } from '@/lib/i18n';

export function QuickCaptureDialog({ open, onOpenChange, defaultClientId = null }:
  { open: boolean; onOpenChange: (o: boolean) => void; defaultClientId?: number | null }) {
  const { t } = useT();
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title={t('capture.title')}>
      <QuickCapture autofocus options defaultClientId={defaultClientId} onSaved={() => onOpenChange(false)} />
    </Dialog>
  );
}
