// "People": a row of faces with status rings, like stories. Red means needs attention,
// aqua means something new since the last session, grey means quiet. A tap opens the person's side panel.
import { useState } from 'react';
import { useT } from '@/lib/i18n';
import type { ClientPrepData } from '@/lib/types';
import { Avatar } from '@/components/ui/Avatar';
import { Card, CardHeader } from '@/components/ui/Card';
import { PersonSheet, type PersonStatus } from './PersonSheet';

export function personStatus(c: ClientPrepData): PersonStatus {
  if (c.flag) return { ring: 'attention', word: 'home.people.attention' };
  if (c.has_new) return { ring: 'new', word: 'home.people.new' };
  if (c.session_today) return { ring: 'quiet', word: 'home.people.today' };
  return { ring: 'quiet', word: '' };
}

export function PeopleRow({ people }: { people: ClientPrepData[] }) {
  const { t } = useT();
  const [open, setOpen] = useState<ClientPrepData | null>(null);
  const attention = people.filter((p) => p.flag).length, fresh = people.filter((p) => !p.flag && p.has_new).length;
  const sub = [attention ? t('home.people.attentionCount', { count: attention }) : '', fresh ? t('home.people.newCount', { count: fresh }) : ''].filter(Boolean).join(' · ');

  return (
    <Card>
      <CardHeader title={t('home.people')} sub={sub || undefined} />
      <div className="scroll-x no-scrollbar -mt-2 flex gap-5 px-5 pb-5 pt-3">
        {people.map((p) => {
          const s = personStatus(p);
          return (
            <button key={p.client_id} type="button" onClick={() => setOpen(p)}
              className="group flex w-[76px] flex-none flex-col items-center gap-2 rounded-xl text-center outline-none focus-visible:ring-2 focus-visible:ring-primary">
              <Avatar name={p.name} size="xl" ring={s.ring} className="transition-transform group-hover:scale-105" />
              <div className="w-full truncate text-[13px] font-semibold">{p.name.split(' ')[0]}</div>
              {s.word && <div className={`-mt-1.5 text-[11px] font-semibold ${s.ring === 'attention' ? 'text-danger' : s.ring === 'new' ? 'text-primary' : 'text-text-3'}`}>{t(s.word)}</div>}
            </button>
          );
        })}
      </div>
      <PersonSheet person={open} status={personStatus} onClose={() => setOpen(null)} />
    </Card>
  );
}
