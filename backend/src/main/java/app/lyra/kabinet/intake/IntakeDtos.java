package app.lyra.kabinet.intake;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;

public final class IntakeDtos {
    private IntakeDtos() {}

    public record IntakeIn(String request, String expectations, String context, String risks, String attention) {
        String v(String s) { return s == null ? "" : s.strip(); }
    }

    public record IntakeOut(Long clientId, String request, String expectations, String context, String risks,
                            String attention, Instant updatedAt) {
        public static IntakeOut empty(Long clientId) {
            return new IntakeOut(clientId, "", "", "", "", "", null);
        }

        public static IntakeOut of(Intake i) {
            return new IntakeOut(i.getClientId(), i.getRequest(), i.getExpectations(), i.getContext(), i.getRisks(),
                    i.getAttention(), i.getUpdatedAt());
        }
    }

    public record ConsentIn(@NotBlank @Pattern(regexp = "notes|recording") String kind, String note) {}

    public record ConsentOut(Long id, Long clientId, String kind, String note, Instant grantedAt, Instant revokedAt) {
        public static ConsentOut of(Consent c) {
            return new ConsentOut(c.getId(), c.getClientId(), c.getKind(), c.getNote(), c.getGrantedAt(), c.getRevokedAt());
        }
    }
}
