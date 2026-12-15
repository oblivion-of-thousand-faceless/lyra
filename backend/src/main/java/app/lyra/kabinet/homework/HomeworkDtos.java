package app.lyra.kabinet.homework;

import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.time.LocalDate;

public final class HomeworkDtos {
    private HomeworkDtos() {}

    public record HomeworkIn(@NotBlank String text, LocalDate dueOn, Long sessionId) {}

    public record HomeworkOut(Long id, Long clientId, Long sessionId, String text, LocalDate dueOn,
                              Instant doneAt, String doneBy, String reflection, Instant reflectedAt, Instant createdAt, String createdBy) {
        public static HomeworkOut of(Homework h) {
            return new HomeworkOut(h.getId(), h.getClientId(), h.getSessionId(), h.getText(), h.getDueOn(),
                    h.getDoneAt(), h.getDoneBy(), h.getReflection(), h.getReflectedAt(), h.getCreatedAt(), h.getCreatedBy());
        }
    }
}
