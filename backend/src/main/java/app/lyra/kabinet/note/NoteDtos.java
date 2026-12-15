package app.lyra.kabinet.note;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class NoteDtos {
    private NoteDtos() {}

    public static final String KINDS = "note|memo";

    public record NoteIn(
            @NotBlank String text,
            @Size(max = 36) String clientUuid,
            Instant capturedAt,
            Long clientId,
            @Pattern(regexp = KINDS) String kind
    ) {}

    public record NoteAttach(Long clientId, Long sessionId) {}

    public record NoteOut(Long id, String clientUuid, Long clientId, Long sessionId, String text, String kind,
                          Instant capturedAt, Instant attachedAt, Instant createdAt, Instant updatedAt) {
        public static NoteOut of(Note n) {
            return new NoteOut(n.getId(), n.getClientUuid(), n.getClientId(), n.getSessionId(), n.getText(), n.getKind(),
                    n.getCapturedAt(), n.getAttachedAt(), n.getCreatedAt(), n.getUpdatedAt());
        }
    }

    public record BatchResult(String clientUuid, NoteOut note, String error) {}
}
