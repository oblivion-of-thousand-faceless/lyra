package app.lyra.kabinet.therapist;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * One single-use way past the authenticator app.
 *
 * Only the hash is kept, like a password or a magic link: the codes themselves exist once, in the
 * response that creates them, and after that nobody — including us — can read them back.
 */
@Entity
@Table(name = "totp_recovery_codes")
public class TotpRecoveryCode {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "code_hash", nullable = false)
    private String codeHash;
    @Column(name = "used_at")
    private Instant usedAt;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public String getCodeHash() { return codeHash; }
    public void setCodeHash(String v) { codeHash = v; }
    public Instant getUsedAt() { return usedAt; }
    public void setUsedAt(Instant v) { usedAt = v; }
    public Instant getCreatedAt() { return createdAt; }
}
