// "Create": a speed dial above the round button — label on the left, round icon on the right,
// the icons sitting exactly on the button's axis, with no box around them (Material). A thought is the
// fourth item, not the hero (Taras, 2026-09-15). The trigger button lives separately (CreateFab).
import { useState, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { useMutation } from '@tanstack/react-query';
import { toast } from 'sonner';
import * as Menu from '@radix-ui/react-dropdown-menu';
import { CalendarPlus, FileText, PenLine, UserPlus } from 'lucide-react';
import { api } from '@/lib/api';
import { useT } from '@/lib/i18n';
import { ClientPicker } from '@/components/domain/ClientPicker';
import { ClientFormDialog } from '@/components/domain/ClientForm';

export function CreateMenu({ trigger, onCapture, onOpenChange }:
  { trigger: ReactNode; onCapture: () => void; onOpenChange?: (o: boolean) => void }) {
  const { t } = useT();
  const nav = useNavigate();
  const [picking, setPicking] = useState(false);
  const [client, setClient] = useState(false);
  const session = useMutation({
    mutationFn: (clientId: number) => api.createSession(clientId).then((s) => ({ s, clientId })),
    onSuccess: ({ s, clientId }) => nav(`/clients/${clientId}/sessions/${s.id}`),
    onError: (e) => toast.error((e as Error).message),
  });
  // the button is 56px: a 44px circle sits on its axis when the right offset is (56 − 44) / 2 = 6px
  const item = 'group flex cursor-pointer items-center justify-end gap-3 pr-[6px] outline-none';
  const label = 'pill bg-panel px-3.5 py-1.5 text-sm font-semibold [box-shadow:var(--elev)] transition-colors group-data-[highlighted]:bg-cta group-data-[highlighted]:text-cta-ink';
  const dot = 'flex h-11 w-11 items-center justify-center rounded-full bg-panel text-primary shadow-[var(--shadow-2)] transition-transform group-data-[highlighted]:scale-110';

  return (
    <>
      {/* modal is off: the scroll lock turns body into the scroll container and sticky elements start jumping */}
      <Menu.Root modal={false} onOpenChange={onOpenChange}>
        <Menu.Trigger asChild>{trigger}</Menu.Trigger>
        <Menu.Portal>
          <Menu.Content align="end" side="top" sideOffset={14} avoidCollisions={false} className="z-50 flex flex-col gap-3 outline-none fade-in">
            <Menu.Item className={item} onSelect={onCapture}><span className={label}>{t('create.thought')}</span><span className={`${dot} text-text-2`}><PenLine size={19} /></span></Menu.Item>
            <Menu.Item className={item} onSelect={() => setClient(true)}><span className={label}>{t('create.client')}</span><span className={dot}><UserPlus size={19} /></span></Menu.Item>
            <Menu.Item className={item} onSelect={() => nav('/calendar?new=1')}><span className={label}>{t('create.appointment')}</span><span className={dot}><CalendarPlus size={19} /></span></Menu.Item>
            <Menu.Item className={item} onSelect={() => setPicking(true)}><span className={label}>{t('create.session')}</span><span className={dot}><FileText size={19} /></span></Menu.Item>
          </Menu.Content>
        </Menu.Portal>
      </Menu.Root>
      <ClientPicker open={picking} onOpenChange={setPicking} title={t('create.sessionWith')} onPick={(c) => session.mutate(c.id)} />
      <ClientFormDialog open={client} onOpenChange={setClient} onSaved={(c) => nav(`/clients/${c.id}`)} />
    </>
  );
}
