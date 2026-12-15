package app.lyra.kabinet.session;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class SessionDtos {
    private SessionDtos() {}

    public record SessionIn(LocalDate heldOn, @Min(0) @Max(600) Integer durationMin, String rawNotes, String template) {}

    public record SessionOut(Long id, Long clientId, LocalDate heldOn, Integer durationMin, String rawNotes,
                             String template, List<String> sectionKeys,
                             Map<String, String> protocol, Map<String, String> protocolGenerated,
                             String protocolSource, String riskLevel, String riskNote, boolean hasNote,
                             BigDecimal fee, Instant paidAt, BigDecimal paidAmount, Instant startedAt,
                             Instant createdAt, Instant updatedAt) {}

    public record GenerateOut(SessionOut session, String source, String reason) {}
}
