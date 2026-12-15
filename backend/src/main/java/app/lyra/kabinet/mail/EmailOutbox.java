package app.lyra.kabinet.mail;

import jakarta.persistence.*;

import java.time.Instant;

/** The outgoing mail queue and log. status: queued | sent | failed | logged (no SMTP). */
@Entity
@Table(name = "email_outbox")
public class EmailOutbox {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id")
    private Long therapistId;
    @Column(name = "to_email", nullable = false, length = 254)
    private String toEmail;
    @Column(nullable = false, length = 300)
    private String subject;
    @Column(nullable = false)
    private String body;
    @Column(nullable = false, length = 30)
    private String kind = "";
    @Column(nullable = false, length = 20)
    private String status = "queued";
    @Column(nullable = false)
    private String error = "";
    @Column(name = "sent_at")
    private Instant sentAt;
    /** How many times the send has been tried. A hiccup at the far end is not a reason to lose a letter. */
    @Column(nullable = false)
    private int attempts = 0;
    /** Not before this moment. The wait doubles with each attempt, so a host that is down is not hammered. */
    @Column(name = "next_try_at", nullable = false)
    private Instant nextTryAt = Instant.now();
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public String getToEmail() { return toEmail; }
    public void setToEmail(String v) { toEmail = v; }
    public String getSubject() { return subject; }
    public void setSubject(String v) { subject = v; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int v) { attempts = v; }
    public Instant getNextTryAt() { return nextTryAt; }
    public void setNextTryAt(Instant v) { nextTryAt = v; }
    public String getBody() { return body; }
    public void setBody(String v) { body = v; }
    public String getKind() { return kind; }
    public void setKind(String v) { kind = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public String getError() { return error; }
    public void setError(String v) { error = v; }
    public Instant getSentAt() { return sentAt; }
    public void setSentAt(Instant v) { sentAt = v; }
    public Instant getCreatedAt() { return createdAt; }
}
