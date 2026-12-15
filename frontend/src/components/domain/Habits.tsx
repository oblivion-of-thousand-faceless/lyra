// Habits: the week feed (tap a day) and a month grid. Shared by the portal and the client card.
//
// No streak. A run of days works on loss aversion, and a broken one is the lapse-to-relapse mechanism
// the work is treating — so it is not the first number on a habit row here either, where a therapist
// reads it about somebody else (CLAUDE.md). What is asked for this week, and what was kept over
// thirty days, say the same thing without the flame.
import { clsx } from 'clsx';
import { addDays, format, parseISO, startOfWeek } from 'date-fns';
import { uk as ukLocale, enGB } from 'date-fns/locale';
import { useT } from '@/lib/i18n';
import type { Habit, Lang } from '@/lib/types';
import { Chip } from '@/components/ui/Card';
import { Bar } from '@/components/ui/Charts';

const iso = (d: Date) => format(d, 'yyyy-MM-dd');
const loc = (lang: Lang) => (lang === 'uk' ? ukLocale : enGB);

/** Mon–Sun of the current week. onToggle is portal-only (a therapist does not check in on a client's behalf). */
export function WeekStrip({ habit, today, lang, onToggle, busy }: { habit: Habit; today: string; lang: Lang; onToggle?: (day: string) => void; busy?: boolean }) {
  const start = startOfWeek(parseISO(today), { weekStartsOn: 1 });
  const set = new Set(habit.checks);
  return (
    <div className="grid grid-cols-7 gap-1.5">
      {Array.from({ length: 7 }, (_, i) => {
        const d = addDays(start, i), key = iso(d);
        const done = set.has(key), future = key > today, isToday = key === today;
        const Tag = onToggle && !future ? 'button' : 'div';
        return (
          <Tag key={key} type={Tag === 'button' ? 'button' : undefined} disabled={busy} onClick={onToggle && !future ? () => onToggle(key) : undefined}
            aria-label={`${format(d, 'EEEE d MMM', { locale: loc(lang) })}${done ? ' ✓' : ''}`} aria-pressed={Tag === 'button' ? done : undefined} aria-current={isToday ? 'date' : undefined}
            className={clsx('flex flex-col items-center gap-1 rounded-xl py-1.5 text-[10px] font-semibold uppercase transition-transform',
              onToggle && !future && 'active:scale-95', isToday ? 'text-primary' : 'text-text-3')}>
            <span>{format(d, 'EEEEEE', { locale: loc(lang) })}</span>
            <span className={clsx('flex h-8 w-8 items-center justify-center rounded-full text-sm transition-colors',
              done ? 'bg-success text-success-ink' : future ? 'bg-panel-2 text-transparent' : isToday ? 'ring-2 ring-primary bg-panel-2' : 'bg-panel-3',
              onToggle && !future && !done && 'hover:bg-line')}>{done ? '✓' : format(d, 'd')}</span>
          </Tag>
        );
      })}
    </div>
  );
}

/** 5 weeks × 7 days, like the day calendar in Polaris Atlas: done / missed / still ahead. */
export function MonthGrid({ habit, today }: { habit: Habit; today: string }) {
  const end = startOfWeek(parseISO(today), { weekStartsOn: 1 });
  const start = addDays(end, -28);
  const set = new Set(habit.checks);
  const created = habit.created_at.slice(0, 10);
  return (
    <div className="grid grid-cols-7 gap-1">
      {Array.from({ length: 35 }, (_, i) => {
        const key = iso(addDays(start, i));
        const done = set.has(key), future = key > today, before = key < created;
        // a square, not a bar: in a 7-column grid 28×12 cells read as a bar chart rather than a month
        return <div key={key} title={key} className={clsx('aspect-square rounded-mark', done ? 'bg-success' : future || before ? 'bg-panel-2' : 'bg-panel-3')} />;
      })}
    </div>
  );
}

export function HabitStats({ habit }: { habit: Habit }) {
  const { t } = useT();
  return (
    <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-text-3">
      <span className="whitespace-nowrap">{t('habit.week')}: <b className="text-text-2">{habit.week_done}/{habit.week_target}</b></span>
      <span className="flex items-center gap-1.5 whitespace-nowrap">{t('habit.rate30')}: <b className="text-text-2">{habit.rate30}%</b><Bar value={habit.rate30} max={100} tone={habit.rate30 >= 70 ? 'success' : habit.rate30 >= 40 ? 'warning' : 'danger'} className="w-14" /></span>
    </div>
  );
}

export function HabitTitle({ habit, showBy }: { habit: Habit; showBy?: boolean }) {
  const { t } = useT();
  return (
    <div className="flex min-w-0 flex-wrap items-center gap-2">
      {habit.icon && <span className="text-lg leading-none">{habit.icon}</span>}
      <span className="font-semibold">{habit.title}</span>
      <Chip>{habit.days_per_week === 7 ? t('habit.daily') : `${habit.days_per_week} ${t('habit.perWeek')}`}</Chip>
      {showBy && <Chip tone={habit.created_by === 'therapist' ? 'active' : 'violet'}>{t(habit.created_by === 'therapist' ? 'habit.byTherapist' : 'habit.byClient')}</Chip>}
    </div>
  );
}
