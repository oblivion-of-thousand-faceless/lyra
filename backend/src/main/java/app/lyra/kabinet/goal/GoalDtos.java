package app.lyra.kabinet.goal;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class GoalDtos {
    private GoalDtos() {}

    public record GoalIn(@NotBlank String title, String description, LocalDate targetOn, Boolean visibleToClient) {}

    public record UpdateIn(@Min(0) @Max(10) int score, String note, Long sessionId) {}

    /** by: therapist (from a session) | client (from the portal). */
    public record UpdateOut(Long id, Long sessionId, int score, String note, Instant at, String by) {
        static UpdateOut of(GoalUpdate u) {
            return new UpdateOut(u.getId(), u.getSessionId(), u.getScore(), u.getNote(), u.getAt(), u.getBy());
        }
    }

    public record GoalOut(Long id, Long clientId, String title, String description, String status, LocalDate targetOn,
                          Instant closedAt, Instant createdAt, Integer lastScore, List<UpdateOut> updates,
                          boolean visibleToClient, String createdBy) {}
}
