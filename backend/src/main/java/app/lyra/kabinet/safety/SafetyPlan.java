package app.lyra.kabinet.safety;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * A Stanley-Brown safety plan: warning_signs, coping, people, places, professionals, environment, reasons.
 * One per client; the therapist fills it in (together with the client during a session), and the client sees it in the portal as "I am struggling right now".
 */
@Entity
@Table(name = "safety_plans")
public class SafetyPlan {
    public static final java.util.List<String> SECTIONS = java.util.List.of(
            "warning_signs", "coping", "people", "places", "professionals", "environment", "reasons");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String sections = "{}";
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public String getSections() { return sections; }
    public void setSections(String v) { sections = v; }
    public Instant getUpdatedAt() { return updatedAt; }
}
