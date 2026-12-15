package app.lyra.kabinet.homework;

import jakarta.persistence.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.time.LocalDate;

/**
 * A homework item. A separate entity: it lives between sessions, has a status of its own
 * and outlives the session it appeared in. done_by is client | therapist.
 */
@Entity
@Table(name = "homework")
public class Homework {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(name = "session_id")
    private Long sessionId;
    @Column(nullable = false)
    private String text;
    @Column(name = "due_on")
    private LocalDate dueOn;
    @Column(name = "done_at")
    private Instant doneAt;
    @Column(name = "done_by", nullable = false, length = 20)
    private String doneBy = "";
    /** What the client wrote while marking it done — the therapist sees this before the session */
    @Column(nullable = false)
    private String reflection = "";
    @Column(name = "reflected_at")
    private Instant reflectedAt;
    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;
    /** therapist | client: whose word this task is. The client may change and delete only their own. */
    @Column(name = "created_by", nullable = false, length = 20)
    private String createdBy = "therapist";
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long therapistId) { this.therapistId = therapistId; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long clientId) { this.clientId = clientId; }
    public Long getSessionId() { return sessionId; }
    public void setSessionId(Long sessionId) { this.sessionId = sessionId; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public LocalDate getDueOn() { return dueOn; }
    public void setDueOn(LocalDate dueOn) { this.dueOn = dueOn; }
    public Instant getDoneAt() { return doneAt; }
    public void setDoneAt(Instant doneAt) { this.doneAt = doneAt; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String v) { createdBy = v; }
    public String getDoneBy() { return doneBy; }
    public void setDoneBy(String doneBy) { this.doneBy = doneBy; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }

    public String getReflection() { return reflection; }
    public void setReflection(String reflection) { this.reflection = reflection; }
    public Instant getReflectedAt() { return reflectedAt; }
    public void setReflectedAt(Instant reflectedAt) { this.reflectedAt = reflectedAt; }
    public Instant getReminderSentAt() { return reminderSentAt; }
    public void setReminderSentAt(Instant reminderSentAt) { this.reminderSentAt = reminderSentAt; }

    public void toggle(String by) {
        if (doneAt == null) { doneAt = Instant.now(); doneBy = by; }
        else { doneAt = null; doneBy = ""; }
    }
}
