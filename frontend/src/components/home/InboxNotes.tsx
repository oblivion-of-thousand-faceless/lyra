// "Jotted down quickly": thoughts with no client attached. Capture happens in one place only — the
// button in the side panel and the n key; this view holds only what is already written, with a "to a client" action.
import { PenLine } from 'lucide-react';
import { useT } from '@/lib/i18n';
import type { Note, PendingNote } from '@/lib/types';
import { Card, CardHeader, Chip, EmptyState } from '@/components/ui/Card';
import { NoteList } from '@/components/domain/NoteList';

export function InboxNotes({ notes, pending }: { notes: Note[]; pending: PendingNote[] }) {
  const { t } = useT();
  const count = notes.length + pending.length;
  return (
    <Card>
      <CardHeader title={t('home.inbox')} action={count ? <Chip>{count}</Chip> : undefined} />
      {count
        ? <NoteList notes={notes} pending={pending} mode="unattached" />
        : <EmptyState icon={<PenLine />} title={t('home.inboxEmpty')} className="py-8" />}
    </Card>
  );
}
