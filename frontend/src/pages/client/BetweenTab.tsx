// Between sessions: everything that happens in the client's life outside the office — homework, goals,
// habits, the journal, notes. The add forms are single-row pills, not questionnaires.
import { clsx } from 'clsx';
import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Plus } from 'lucide-react';
import { api } from '@/lib/api';
import { keys } from '@/lib/queries';
import { useT } from '@/lib/i18n';
import { todayISO } from '@/lib/format';
import type { Habit, JournalEntry, Note } from '@/lib/types';
import { Card, CardHeader, EmptyState } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import { Dialog } from '@/components/ui/Dialog';
import { QuickCapture } from '@/components/domain/QuickCapture';
import { NoteList } from '@/components/domain/NoteList';
import { HomeworkList } from '@/components/domain/HomeworkList';
import { GoalList, NewGoalForm } from '@/components/domain/GoalList';
import { HabitStats, HabitTitle, MonthGrid, WeekStrip } from '@/components/domain/Habits';
import { JournalEntryView } from '@/components/domain/Journal';
import { MethodsSection } from './MethodsSection';
import { AppsSection } from './AppsSection';
import { DatePicker } from '@/components/ui/DatePicker';

/** Table of contents: there are several sections, so a list at the top scrolls to the one you want. */
/**
 * The sections of a tab, as chips.
 *
 * Wrapped rather than scrolled sideways: on a phone the strip held 611px of chips in 374px at
 * `scrollLeft: 0`, so «Доступ», «Оплати» and «Журнал» were simply off-screen with no fade, arrow or any
 * hint that it scrolled — and the one the address asked for was never brought into view. Eight short
 * chips wrap into two rows and all of them are reachable.
 *
 * `active` is the section a link pointed at, so the chip that matches says so.
 */
export function Anchors({ items, active }: { items: { id: string; label: string }[]; active?: string }) {
  // The chip that is lit is the section actually on screen, not the one the address asked for once:
  // clicking «Журнал» scrolled the page and left «Домашнє» lit, which is a signpost pointing the wrong
  // way. An observer watches the sections themselves, so scrolling by hand moves it too.
  const [here, setHere] = useState(active);
  useEffect(() => setHere(active), [active]);
  useEffect(() => {
    const seen = new Map<string, number>();
    const io = new IntersectionObserver((entries) => {
      entries.forEach((e) => seen.set(e.target.id, e.intersectionRatio));
      const best = [...seen.entries()].filter(([, r]) => r > 0).sort((a, b) => b[1] - a[1])[0];
      if (best) setHere(best[0]);
    }, { rootMargin: '-72px 0px -55% 0px', threshold: [0, 0.25, 0.5, 1] });
    items.forEach((a) => { const el = document.getElementById(a.id); if (el) io.observe(el); });
    return () => io.disconnect();
  }, [items]);
  return (
    <nav className="-mx-1 flex flex-wrap gap-1.5 px-1">
      {items.map((a) => (
        <a key={a.id} href={`#${a.id}`} aria-current={a.id === here ? 'location' : undefined}
          onClick={(e) => { e.preventDefault(); setHere(a.id); document.getElementById(a.id)?.scrollIntoView({ behavior: 'smooth', block: 'start' }); }}
          className={clsx('flex-none whitespace-nowrap pill px-3 py-1 text-[13px] font-semibold transition-colors',
            a.id === here ? 'bg-cta text-cta-ink' : 'bg-panel-2 text-text-2 hover:bg-panel-3 hover:text-text')}>{a.label}</a>
      ))}
    </nav>
  );
}

/** Scroll to the section an old link pointed at (`?tab=homework`). */
export function useAnchorScroll(anchor: string) {
  useEffect(() => {
    if (!anchor) return;
    // the sections load their data and grow; we wait until the page height stops changing
    let tries = 0, height = 0;
    const tick = () => {
      const el = document.getElementById(anchor);
      const now = document.body.scrollHeight;
      if (el && (now === height || tries > 20)) {
        el.scrollIntoView({ behavior: 'smooth', block: 'start' });
        // Once more when everything below has finished loading — a section that grows under the scroll
        // leaves the reader short of it. But only if they have not started reading: an un-cancellable
        // second jump yanks the page back from under somebody who has begun to scroll themselves.
        const settled = window.scrollY;
        timer = window.setTimeout(() => {
          if (Math.abs(window.scrollY - settled) < 24) document.getElementById(anchor)?.scrollIntoView({ block: 'start' });
        }, 900);
        return;
      }
      height = now; tries += 1; timer = window.setTimeout(tick, 100);
    };
    let timer = window.setTimeout(tick, 100);
    return () => window.clearTimeout(timer);
  }, [anchor]);
}

export const Section = ({ id, children }: { id: string; children: React.ReactNode }) => <section id={id} className="scroll-mt-24">{children}</section>;

const pillInput = 'h-10 rounded-full border-0 bg-panel-2 px-4 text-[14px] outline-none placeholder:text-text-3 focus:ring-4 focus:ring-primary-soft';

export function BetweenTab({ clientId, notes, habits, journal, anchor }: { clientId: number; notes: Note[]; habits: Habit[]; journal: JournalEntry[]; anchor: string }) {
  const { t, lang } = useT();
  useAnchorScroll(anchor);
  return (
    <div className="grid gap-5">
      <Anchors active={anchor} items={[{ id: 'homework', label: t('tab.homework') }, { id: 'methods', label: t('tab.methods') }, { id: 'apps', label: t('apps.title') }, { id: 'goals', label: t('tab.goals') }, { id: 'habits', label: t('tab.habits') }, { id: 'journal', label: t('tab.journal') }, { id: 'notes', label: t('tab.notes') }]} />
      <Section id="homework"><HomeworkSection clientId={clientId} /></Section>
      <Section id="methods"><MethodsSection clientId={clientId} /></Section>
      <Section id="apps"><AppsSection clientId={clientId} /></Section>
      <Section id="goals"><GoalsSection clientId={clientId} /></Section>
      <Section id="habits"><HabitsSection clientId={clientId} habits={habits} /></Section>
      <Section id="journal">
        <Card>
          <CardHeader title={t('journal.title')} sub={journal.length ? String(journal.length) : undefined} />
          {journal.length
            ? <div className="divide-y divide-line">{journal.map((e) => <JournalEntryView key={e.id} e={e} lang={lang} />)}</div>
            : <EmptyState title={t('journal.none')} hint={t('journal.noneTherapist')} className="py-6" />}
        </Card>
      </Section>
      <Section id="notes">
        <Card>
          <CardHeader title={t('tab.notes')} />
          <div className="px-5 pb-2"><QuickCapture clientId={clientId} compact /></div>
          <NoteList notes={notes} mode="client" />
        </Card>
      </Section>
    </div>
  );
}

function HomeworkSection({ clientId }: { clientId: number }) {
  const { t } = useT();
  const qc = useQueryClient();
  const { data = [] } = useQuery({ queryKey: keys.homework(clientId), queryFn: () => api.homework(clientId) });
  const [text, setText] = useState('');
  const [due, setDue] = useState('');
  const create = useMutation({ mutationFn: () => api.createHomework(clientId, { text, due_on: due || null }), onSuccess: () => { setText(''); setDue(''); qc.invalidateQueries({ queryKey: ['homework', clientId] }); } });
  const open = data.filter((h) => !h.done_at), done = data.filter((h) => h.done_at);
  // done with a reflection is what there is something to ask about: we show it up front and hide only the long tail
  const [showDone, setShowDone] = useState(true);
  return (
    <Card>
      <CardHeader title={t('tab.homework')} sub={open.length ? t('hw.openCount', { count: open.length }) : undefined} />
      <form className="flex flex-wrap gap-2 px-5 pb-3" onSubmit={(e) => { e.preventDefault(); if (text.trim()) create.mutate(); }}>
        <input value={text} onChange={(e) => setText(e.target.value)} placeholder={t('hw.placeholder')} className={`${pillInput} min-w-[200px] flex-1`} />
        <DatePicker variant="soft" value={due} onChange={setDue} label={t('hw.due')} presets="due" min={todayISO()} />
        <Button type="submit" variant="primary" disabled={!text.trim()} loading={create.isPending}><Plus size={16} />{t('common.add')}</Button>
      </form>
      <HomeworkList items={open} clientId={clientId} />
      {done.length > 0 && (
        <div className="border-t border-line">
          <button type="button" className="w-full px-5 py-2.5 text-left text-[13px] font-semibold text-text-2 hover:text-text" onClick={() => setShowDone(!showDone)}>{t('hw.completed')} · {done.length} {showDone ? '↑' : '↓'}</button>
          {showDone && <HomeworkList items={done.slice(0, 5)} clientId={clientId} />}
          {showDone && done.length > 5 && <div className="px-5 pb-3 text-[13px] text-text-3">{t('feed.more', { count: done.length - 5 })}</div>}
        </div>
      )}
    </Card>
  );
}

function GoalsSection({ clientId }: { clientId: number }) {
  const { t } = useT();
  const { data = [] } = useQuery({ queryKey: keys.goals(clientId), queryFn: () => api.goals(clientId) });
  const [adding, setAdding] = useState(false);
  return (
    <Card>
      <CardHeader title={t('goal.title')} action={<Button size="sm" variant="primary" onClick={() => setAdding(true)}><Plus size={14} />{t('goal.new')}</Button>} />
      <GoalList goals={data} clientId={clientId} />
      <Dialog open={adding} onOpenChange={setAdding} title={t('goal.new')}><NewGoalForm clientId={clientId} onDone={() => setAdding(false)} /></Dialog>
    </Card>
  );
}

/**
 * Habits that were assigned here before habits moved out.
 *
 * There is no «assign a habit» any more. The portal has no habit tracker — habits, the marathon and
 * goals are the method app's (Taras, 2026-09-18/19) — so a habit created on this card was a row the
 * client could never see or tick: the therapist assigned it, the screen said so, and nothing arrived.
 * What is left is what already exists, so it can be read, archived and removed; with nothing to show,
 * the card is not drawn at all. A habit for a client is set inside their app, from the apps card.
 */
function HabitsSection({ clientId, habits }: { clientId: number; habits: Habit[] }) {
  const { t, lang } = useT();
  const qc = useQueryClient();
  const [showArchived, setShowArchived] = useState(false);
  const { data: archived = [] } = useQuery({ queryKey: [...keys.habits(clientId), 'archived'], queryFn: () => api.habits(clientId, true) });
  const invalidate = () => qc.invalidateQueries({ queryKey: ['habits', clientId] });
  const patch = useMutation({ mutationFn: ({ id, p }: { id: number; p: Record<string, unknown> }) => api.patchHabit(id, p), onSuccess: invalidate });
  const remove = useMutation({ mutationFn: (id: number) => api.deleteHabit(id), onSuccess: invalidate });
  const today = todayISO();
  // a habit a method prescribes belongs to that method's screen, here as in the portal (CLAUDE.md):
  // «Між сесіями» was repeating all eight of them with full month grids, six of them empty
  const list = showArchived
    ? archived.filter((h) => h.archived_at && !h.method_run_id)
    : habits.filter((h) => !h.method_run_id);
  if (!list.length && !showArchived && !archived.some((h) => h.archived_at && !h.method_run_id)) return null;
  return (
    <Card>
      <CardHeader title={t('habit.title')} action={<div className="flex gap-2"><Button size="sm" variant={showArchived ? 'primary' : 'ghost'} onClick={() => setShowArchived(!showArchived)}>{t('habit.archived')}</Button></div>} />
      {list.length ? (
        <div className="divide-y divide-line">
          {list.map((h) => (
            <div key={h.id} className="grid gap-3 px-5 py-4 md:grid-cols-[1fr_auto] md:items-start">
              <div className="grid min-w-0 gap-2"><HabitTitle habit={h} showBy /><HabitStats habit={h} /><div className="max-w-xs"><WeekStrip habit={h} today={today} lang={lang} /></div></div>
              <div className="grid gap-2 md:w-52">
                <MonthGrid habit={h} today={today} />
                <div className="flex gap-2">
                  <Button size="sm" onClick={() => patch.mutate({ id: h.id, p: { archived: !h.archived_at } })}>{h.archived_at ? t('habit.unarchive') : t('habit.archive')}</Button>
                  <Button size="sm" variant="ghost" onClick={() => remove.mutate(h.id)}>{t('common.delete')}</Button>
                </div>
              </div>
            </div>
          ))}
        </div>
      ) : showArchived
        // «this client has no habits» while seven of them are one click away is not an empty state
        ? <EmptyState title={t('habit.noArchived')} className="py-6" />
        : <EmptyState title={t('habit.none')} hint={t('habit.noneTherapist')} className="py-6" />}
    </Card>
  );
}
