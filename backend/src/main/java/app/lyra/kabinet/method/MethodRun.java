package app.lyra.kabinet.method;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/** A method assigned to a client. active | paused | done. */
@Entity
@Table(name = "method_runs")
public class MethodRun {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(name = "method_id", nullable = false)
    private Long methodId;
    @Column(name = "started_on", nullable = false)
    private LocalDate startedOn;
    @Column(nullable = false, length = 20)
    private String status = "active";
    @Column(name = "finished_on")
    private LocalDate finishedOn;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public Long getMethodId() { return methodId; }
    public void setMethodId(Long v) { methodId = v; }
    public LocalDate getStartedOn() { return startedOn; }
    public void setStartedOn(LocalDate v) { startedOn = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public LocalDate getFinishedOn() { return finishedOn; }
    public void setFinishedOn(LocalDate v) { finishedOn = v; }
    public Instant getCreatedAt() { return createdAt; }
}
