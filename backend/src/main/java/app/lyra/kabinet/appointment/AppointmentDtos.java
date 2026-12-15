package app.lyra.kabinet.appointment;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;

public final class AppointmentDtos {
    /** The longest a session may be. Also the width a conflict check has to look either way. */
    public static final int MAX_MINUTES = 600;

    private AppointmentDtos() {}

    public static final String STATUSES = "planned|held|cancelled|no_show";
    public static final String KINDS = "|online|in_person";

    public record AppointmentIn(
            @NotNull Long clientId,
            @NotNull Instant startsAt,
            @Min(5) @Max(600) Integer durationMin,
            @Pattern(regexp = KINDS) String kind,
            String location,
            String note,
            /** repeat weekly this many times (0 — a single appointment) */
            @Min(0) @Max(52) Integer repeatWeeks
    ) {}

    public record AppointmentOut(Long id, Long clientId, String clientName, Long sessionId, Instant startsAt, Instant endsAt,
                                 String status, String kind, String location, String note, Long seriesId,
                                 Instant reminderSentAt) {}
}
