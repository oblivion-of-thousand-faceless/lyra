package app.lyra.kabinet.habit;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class HabitDtos {
    private HabitDtos() {}

    public record HabitIn(@NotBlank String title, String icon, @Min(1) @Max(7) Integer daysPerWeek) {}

    /**
     * A habit with statistics relative to the client's "today": ticks over 35 days (a month grid),
     * the week as x/target, the 30-day completion rate and the total number of ticks. No streak: a run
     * of days works on loss aversion, and a broken one is the lapse-to-relapse mechanism the work is
     * treating — a field that still exists comes back, so it is gone from here (CLAUDE.md).
     */
    public record HabitOut(Long id, Long clientId, String title, String icon, int daysPerWeek, String createdBy,
                           /** The run that prescribes it, when a method does: such a habit lives on that
                            *  method's screen and nowhere else, on both sides of the product. */
                           Long methodRunId,
                           Instant archivedAt, Instant createdAt, List<LocalDate> checks, int weekDone,
                           int weekTarget, int rate30, long total, boolean doneToday) {}
}
