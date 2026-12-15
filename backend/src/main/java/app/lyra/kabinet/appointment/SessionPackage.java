package app.lyra.kabinet.appointment;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/**
 * A block of sessions paid for in advance. How many are used is never stored: it is counted from the
 * appointments that point at this package, because a package is bought before the sessions exist and
 * a stored counter drifts away from the calendar the first time a meeting is moved or cancelled.
 */
@Entity
@Table(name = "session_packages")
public class SessionPackage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    /** The money itself lives in `payments`; this only points at it. */
    @Column(name = "payment_id")
    private Long paymentId;
    @Column(nullable = false)
    private int total;
    @Column(nullable = false)
    private String note = "";
    @Column(name = "expires_on")
    private LocalDate expiresOn;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public Long getPaymentId() { return paymentId; }
    public void setPaymentId(Long v) { paymentId = v; }
    public int getTotal() { return total; }
    public void setTotal(int v) { total = v; }
    public String getNote() { return note; }
    public void setNote(String v) { note = v; }
    public LocalDate getExpiresOn() { return expiresOn; }
    public void setExpiresOn(LocalDate v) { expiresOn = v; }
    public Instant getCreatedAt() { return createdAt; }
}
