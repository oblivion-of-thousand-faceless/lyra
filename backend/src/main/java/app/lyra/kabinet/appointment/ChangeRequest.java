package app.lyra.kabinet.appointment;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * A client asking for a different time. It is a request, not a change: inside the practice's own
 * window the client moves the meeting themselves and no row is written here at all.
 *
 * `seenStartsAt` is the time the client was looking at. If the therapist has moved the meeting since,
 * the request is about a meeting that no longer exists — answered with a conflict rather than applied
 * to whatever happens to be there now.
 */
@Entity
@Table(name = "appointment_change_requests")
public class ChangeRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(name = "appointment_id", nullable = false)
    private Long appointmentId;
    /**
     * Two answers to one request. Accepting locks the therapist's row; declining did not, so an accept
     * and a decline could both commit — the calendar moved and the screen said "refused". The second
     * answer is now a 409.
     */
    @Version
    @Column(nullable = false)
    private Long version;   // null until Hibernate stamps it: a `0L` default makes Spring Data merge a new row
    /** reschedule | cancel */
    @Column(nullable = false, length = 12)
    private String kind;
    @Column(name = "proposed_at")
    private Instant proposedAt;
    @Column(name = "seen_starts_at", nullable = false)
    private Instant seenStartsAt;
    @Column(nullable = false)
    private String note = "";
    /** pending | accepted | declined | stale */
    @Column(nullable = false, length = 10)
    private String status = "pending";
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @Column(name = "decided_at")
    private Instant decidedAt;
    /** True when the practice's own policy answered it and no human had to. */
    @Column(name = "self_service", nullable = false)
    private boolean selfService;
    @Column(name = "seen_by_therapist_at")
    private Instant seenByTherapistAt;

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public Long getAppointmentId() { return appointmentId; }
    public void setAppointmentId(Long v) { appointmentId = v; }
    public String getKind() { return kind; }
    public void setKind(String v) { kind = v; }
    public Instant getProposedAt() { return proposedAt; }
    public void setProposedAt(Instant v) { proposedAt = v; }
    public Instant getSeenStartsAt() { return seenStartsAt; }
    public void setSeenStartsAt(Instant v) { seenStartsAt = v; }
    public String getNote() { return note; }
    public void setNote(String v) { note = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDecidedAt() { return decidedAt; }
    public void setDecidedAt(Instant v) { decidedAt = v; }
    public boolean isSelfService() { return selfService; }
    public void setSelfService(boolean v) { selfService = v; }
    public Instant getSeenByTherapistAt() { return seenByTherapistAt; }
    public void setSeenByTherapistAt(Instant v) { seenByTherapistAt = v; }
}
