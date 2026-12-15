package app.lyra.kabinet.goal;

import jakarta.persistence.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.time.LocalDate;

/** A treatment goal (the therapist's, or the client's own goal from the portal). status: active | achieved | dropped. Progress lives in GoalUpdate (0–10) recorded from sessions. */
@Entity
@Table(name = "goals")
public class Goal {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(nullable = false)
    private String title;
    @Column(nullable = false)
    private String description = "";
    @Column(nullable = false, length = 20)
    private String status = "active";
    @Column(name = "target_on")
    private LocalDate targetOn;
    @Column(name = "closed_at")
    private Instant closedAt;
    @Column(name = "visible_to_client", nullable = false)
    private boolean visibleToClient = false;
    @Column(name = "created_by", nullable = false, length = 20)
    private String createdBy = "therapist";
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public String getTitle() { return title; }
    public void setTitle(String v) { title = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { description = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public LocalDate getTargetOn() { return targetOn; }
    public void setTargetOn(LocalDate v) { targetOn = v; }
    public Instant getClosedAt() { return closedAt; }
    public void setClosedAt(Instant v) { closedAt = v; }
    public boolean isVisibleToClient() { return visibleToClient; }
    public void setVisibleToClient(boolean v) { visibleToClient = v; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String v) { createdBy = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
