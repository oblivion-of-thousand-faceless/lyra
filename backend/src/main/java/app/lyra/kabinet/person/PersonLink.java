package app.lyra.kabinet.person;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * One card's participation in a person. Its own row, and its own revocation: leaving one therapist
 * must not undo the others, and a card whose access ended is shown as ended rather than silently
 * vanishing from the switcher — a thing that disappears without explanation is the same bug twice.
 */
@Entity
@Table(name = "person_links")
public class PersonLink {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "person_id", nullable = false)
    private Long personId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(name = "linked_at", nullable = false)
    private Instant linkedAt = Instant.now();
    @Column(name = "revoked_at")
    private Instant revokedAt;

    public Long getId() { return id; }
    public Long getPersonId() { return personId; }
    public void setPersonId(Long v) { personId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public Instant getRevokedAt() { return revokedAt; }
    public void setRevokedAt(Instant v) { revokedAt = v; }
}
