package app.lyra.kabinet.person;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * A one-time code shown inside a card's own session, so that linking two cards proves two live
 * sessions rather than possession of two magic links. Only the hash is stored: a database leak hands
 * out nothing that can be typed in anywhere.
 */
@Entity
@Table(name = "person_merge_codes")
public class MergeCode {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(name = "code_hash", nullable = false, length = 64)
    private String codeHash;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "used_at")
    private Instant usedAt;
    /** How many times this row has been guessed at. Five, and it is dead whatever the next guess is. */
    @Column(nullable = false)
    private int attempts;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public String getCodeHash() { return codeHash; }
    public void setCodeHash(String v) { codeHash = v; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant v) { expiresAt = v; }
    public Instant getUsedAt() { return usedAt; }
    public void setUsedAt(Instant v) { usedAt = v; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int v) { attempts = v; }
}
