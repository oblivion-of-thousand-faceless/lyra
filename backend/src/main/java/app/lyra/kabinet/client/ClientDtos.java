package app.lyra.kabinet.client;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ClientDtos {
    private ClientDtos() {}

    public static final String CHANNELS = "|mindly|in_person|skype|other";
    public static final String STATUSES = "active|paused|finished";
    public static final String RISKS = "|low|medium|high";

    public record ClientIn(
            @NotBlank @Size(max = 200) String name,
            @Pattern(regexp = CHANNELS) String channel,
            @Pattern(regexp = STATUSES) String status,
            LocalDate startedOn,
            @Size(max = 100) String rate,
            @Size(max = 100) String frequency,
            String note,
            List<@Size(max = 40) String> tags,
            @Size(max = 254) String email,
            @Size(max = 40) String phone,
            @Pattern(regexp = RISKS) String riskLevel,
            BigDecimal feeDefault,
            @Pattern(regexp = "[A-Z]{3}") String currency,
            @Size(max = 120) String city,
            @Pattern(regexp = "[A-Z]{2}") String countryCode
    ) {}

    /** The summary for the list and the record: what matters about the person right now, at a single glance. */
    public record Summary(LocalDate lastSessionOn, Instant nextAppointmentAt, int openHomework, int sessionsCount,
                          String lastMeasure, Integer lastMeasureScore, String lastMeasureBand, Integer lastMood,
                          int pendingMeasures, int unfiledNotes) {}

    public record ClientOut(
            Long id, String name, String channel, String status, LocalDate startedOn,
            String rate, String frequency, String note, Instant archivedAt, Instant createdAt, Instant updatedAt,
            List<String> tags, String email, String phone, String riskLevel, BigDecimal feeDefault, String currency,
            String city, String countryCode, String regionCode,
            Instant closedAt, String closingNote, String closingPlan,
            Summary summary
    ) {}
}
