package app.lyra.kabinet.habit;

import jakarta.persistence.*;

import java.time.Instant;

/** A client's habit. Either the client creates it in the portal or the therapist assigns it; the target is days per week (1–7). */
@Entity
@Table(name = "habits")
public class Habit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(nullable = false)
    private String title;
    @Column(nullable = false, length = 8)
    private String icon = "";
    @Column(name = "days_per_week", nullable = false)
    private int daysPerWeek = 7;
    @Column(name = "created_by", nullable = false, length = 20)
    private String createdBy = "client";
    @Column(name = "archived_at")
    private Instant archivedAt;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    /** A habit created by a method (a marathon) — it disappears together with the assignment */
    @Column(name = "method_run_id")
    private Long methodRunId;

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public String getTitle() { return title; }
    public void setTitle(String v) { title = v; }
    public String getIcon() { return icon; }
    public void setIcon(String v) { icon = v; }
    public int getDaysPerWeek() { return daysPerWeek; }
    public void setDaysPerWeek(int v) { daysPerWeek = v; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String v) { createdBy = v; }
    public Instant getArchivedAt() { return archivedAt; }
    public void setArchivedAt(Instant v) { archivedAt = v; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant v) { createdAt = v; }
    public Long getMethodRunId() { return methodRunId; }
    public void setMethodRunId(Long v) { methodRunId = v; }
}
