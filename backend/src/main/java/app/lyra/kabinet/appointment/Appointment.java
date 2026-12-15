package app.lyra.kabinet.appointment;

import jakarta.persistence.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

/**
 * An appointment in the calendar. Kept apart from a session: an appointment is the plan, a session is the fact with notes.
 * status: planned | held | cancelled | no_show. series_id groups recurring ones together.
 */
@Entity
@Table(name = "appointments")
public class Appointment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(name = "session_id")
    private Long sessionId;
    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;
    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;
    @Column(nullable = false, length = 20)
    private String status = "planned";
    /** online | in_person | '' */
    @Column(nullable = false, length = 20)
    private String kind = "";
    @Column(nullable = false)
    private String location = "";
    @Column(nullable = false)
    private String note = "";
    @Column(name = "series_id")
    private Long seriesId;
    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;
    /**
     * Until when the client may move or cancel this meeting themselves. Frozen here rather than
     * computed from the current policy: a practice that widens its window must not silently move a
     * date a client was already shown.
     */
    @Column(name = "self_change_until")
    private Instant selfChangeUntil;
    @Column(name = "session_package_id")
    private Long sessionPackageId;
    /** So that accepting a request built against an old time cannot quietly overwrite a newer move. */
    @Version
    @Column(nullable = false)
    private Long version = 0L;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Instant getSelfChangeUntil() { return selfChangeUntil; }
    public void setSelfChangeUntil(Instant v) { selfChangeUntil = v; }
    public Long getSessionPackageId() { return sessionPackageId; }
    public void setSessionPackageId(Long v) { sessionPackageId = v; }
    public Long getVersion() { return version; }

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public Long getSessionId() { return sessionId; }
    public void setSessionId(Long v) { sessionId = v; }
    public Instant getStartsAt() { return startsAt; }
    public void setStartsAt(Instant v) { startsAt = v; }
    public Instant getEndsAt() { return endsAt; }
    public void setEndsAt(Instant v) { endsAt = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public String getKind() { return kind; }
    public void setKind(String v) { kind = v; }
    public String getLocation() { return location; }
    public void setLocation(String v) { location = v; }
    public String getNote() { return note; }
    public void setNote(String v) { note = v; }
    public Long getSeriesId() { return seriesId; }
    public void setSeriesId(Long v) { seriesId = v; }
    public Instant getReminderSentAt() { return reminderSentAt; }
    public void setReminderSentAt(Instant v) { reminderSentAt = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
