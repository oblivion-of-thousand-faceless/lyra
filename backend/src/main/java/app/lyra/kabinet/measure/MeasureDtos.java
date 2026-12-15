package app.lyra.kabinet.measure;

import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.util.List;

public final class MeasureDtos {
    private MeasureDtos() {}

    /** answers = null → a request to the client through the portal; otherwise the therapist entered it themselves. */
    public record MeasureIn(@NotBlank String instrument, List<Integer> answers) {}

    public record AnswersIn(List<Integer> answers) {}

    public record MeasureOut(Long id, Long clientId, String instrument, List<Integer> answers, Integer score, String band,
                             boolean riskFlag, String filledBy, Instant requestedAt, Instant filledAt) {}
}
