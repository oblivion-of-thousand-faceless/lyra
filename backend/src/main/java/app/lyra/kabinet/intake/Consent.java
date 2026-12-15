package app.lyra.kabinet.intake;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * A client's consent. Separate, explicit, revocable — and NOTHING in the product depends on it
 * (GDPR art. 7(4)). This is a record of facts for the therapist as the controller, not a feature switch.
 * kind: notes | recording.
 */
@Entity
@Table(name = "consents")
public class Consent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(nullable = false, length = 30)
    private String kind;
    @Column(nullable = false)
    private String note = "";
    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt = Instant.now();
    @Column(name = "revoked_at")
    private Instant revokedAt;

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long therapistId) { this.therapistId = therapistId; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long clientId) { this.clientId = clientId; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public Instant getGrantedAt() { return grantedAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public void setRevokedAt(Instant revokedAt) { this.revokedAt = revokedAt; }
}
