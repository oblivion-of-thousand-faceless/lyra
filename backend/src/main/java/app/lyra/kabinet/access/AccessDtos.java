package app.lyra.kabinet.access;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class AccessDtos {
    private AccessDtos() {}

    /** `keepOld` leaves the links already issued alive; by default a new one retires them. */
    public record AccessIn(@Min(1) @Max(365) Integer ttlDays, Boolean keepOld) {}

    /** No token and no hash: the therapist's list only carries the state of the link. */
    public record AccessOut(Long id, Long clientId, Instant expiresAt, Instant revokedAt, Instant lastUsedAt, Instant createdAt) {
        public static AccessOut of(ClientAccess a) {
            return new AccessOut(a.getId(), a.getClientId(), a.getExpiresAt(), a.getRevokedAt(), a.getLastUsedAt(), a.getCreatedAt());
        }
    }

    public record AccessCreated(AccessOut access, String url, int retired) {}

    public record PortalHomework(Long id, String text, LocalDate dueOn, Instant doneAt, String reflection, String createdBy) {}

    /** Everything the client sees. Deliberately narrow: the homework only. */
    public record PortalOut(String clientName, String therapistName, List<PortalHomework> homework) {}
}
