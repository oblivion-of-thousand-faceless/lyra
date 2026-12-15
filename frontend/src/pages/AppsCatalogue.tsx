// Apps: separate products the therapist grants a client access to. For now there is one of them
// (Polaris Atlas), but this is the place a marketplace will grow out of (research 7).
import { useQuery } from '@tanstack/react-query';
import { ExternalLink } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { Chip } from '@/components/ui/Card';

export function AppsCatalogue() {
  const { t } = useT();
  // the catalogue is the same for every client, so we ask for it once — it does not depend on the client list
  const { data: clients = [] } = useQuery({ queryKey: keys.clients(), queryFn: () => api.clients() });
  const first = clients[0]?.id ?? 0;
  const { data = [] } = useQuery({ queryKey: keys.clientApps(first), queryFn: () => api.clientApps(first), enabled: !!first });
  if (!data.length) return null;
  return (
    <section>
      <div className="mb-3 font-display text-[16px] font-bold">{t('apps.title')}</div>
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
        {data.map((a) => (
          <div key={a.code} className="surface flex flex-col p-5">
            <div className="flex items-center gap-2">
              <Chip tone="violet"><ExternalLink size={11} />{t('apps.external')}</Chip>
              {!a.ready && <Chip tone="warn">{t('apps.state.offline')}</Chip>}
            </div>
            <div className="mt-3 font-display text-[19px] font-bold leading-tight">{a.name}</div>
            <p className="mt-1.5 mb-0 flex-1 text-[14px] leading-relaxed text-text-2">{a.summary}</p>
          </div>
        ))}
      </div>
    </section>
  );
}
