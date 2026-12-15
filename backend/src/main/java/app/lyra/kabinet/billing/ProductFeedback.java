package app.lyra.kabinet.billing;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * What a client wants to tell the people who build this — not their therapist. The two are different
 * relationships, and a complaint about a button must never arrive in a therapy conversation.
 */
@Entity
@Table(name = "product_feedback")
public class ProductFeedback {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(nullable = false)
    private String body;
    @Column(nullable = false, length = 64)
    private String page = "";
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setTherapistId(Long v) { therapistId = v; }
    public void setClientId(Long v) { clientId = v; }
    public void setBody(String v) { body = v; }
    public void setPage(String v) { page = v; }
    public String getBody() { return body; }
}
