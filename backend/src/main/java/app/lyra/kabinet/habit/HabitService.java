package app.lyra.kabinet.habit;

import app.lyra.kabinet.habit.HabitDtos.HabitOut;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Habit statistics: the week against its target, and how much of the last thirty days was kept. */
@Service
public class HabitService {
    private final HabitRepository habits;
    private final HabitCheckRepository checks;

    public HabitService(HabitRepository habits, HabitCheckRepository checks) {
        this.habits = habits;
        this.checks = checks;
    }

    public List<HabitOut> forClient(Long clientId, LocalDate today, boolean includeArchived) {
        return habits.findAllByClientIdOrderByCreatedAtAsc(clientId).stream()
                .filter(h -> includeArchived || h.getArchivedAt() == null)
                .map(h -> out(h, today)).toList();
    }

    public HabitOut out(Habit h, LocalDate today) {
        LocalDate since = today.minusDays(34);
        var list = checks.findAllByHabitIdAndDayGreaterThanEqualOrderByDayAsc(h.getId(), since).stream().map(HabitCheck::getDay).toList();
        Set<LocalDate> set = new HashSet<>(list);
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        int weekDone = (int) set.stream().filter(d -> !d.isBefore(weekStart) && !d.isAfter(today)).count();
        int rate30 = rate30(set, h, today);
        return new HabitOut(h.getId(), h.getClientId(), h.getTitle(), h.getIcon(), h.getDaysPerWeek(), h.getCreatedBy(),
                h.getMethodRunId(),
                h.getArchivedAt(), h.getCreatedAt(), list, weekDone, h.getDaysPerWeek(), rate30,
                checks.countByHabitId(h.getId()), set.contains(today));
    }

    /** The 30-day percentage against what was expected (days_per_week × 30/7), capped at 100; a young habit counts from its creation date. */
    static int rate30(Set<LocalDate> set, Habit h, LocalDate today) {
        LocalDate created = h.getCreatedAt().atZone(java.time.ZoneOffset.UTC).toLocalDate();
        LocalDate from = today.minusDays(29).isAfter(created) ? today.minusDays(29) : created;
        long days = java.time.temporal.ChronoUnit.DAYS.between(from, today) + 1;
        double expected = days * h.getDaysPerWeek() / 7.0;
        if (expected < 1) return 0;
        long done = set.stream().filter(d -> !d.isBefore(from) && !d.isAfter(today)).count();
        return (int) Math.min(100, Math.round(done * 100.0 / expected));
    }

    /** Toggles the tick for a day; returns true if the day is ticked after the operation. */
    public boolean toggle(Habit h, LocalDate day) {
        var existing = checks.findByHabitIdAndDay(h.getId(), day);
        if (existing.isPresent()) { checks.delete(existing.get()); return false; }
        var c = new HabitCheck();
        c.setHabitId(h.getId());
        c.setDay(day);
        checks.save(c);
        return true;
    }
}
