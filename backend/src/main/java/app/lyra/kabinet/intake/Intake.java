package app.lyra.kabinet.intake;

import jakarta.persistence.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

/** The intake form. One per client, editable at any time, all fields optional. */
@Entity
@Table(name = "intakes")
public class Intake {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(nullable = false)
    private String request = "";
    @Column(nullable = false)
    private String expectations = "";
    @Column(nullable = false)
    private String context = "";
    @Column(nullable = false)
    private String risks = "";
    @Column(nullable = false)
    private String attention = "";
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
    public String getRequest() { return request; }
    public void setRequest(String request) { this.request = request; }
    public String getExpectations() { return expectations; }
    public void setExpectations(String expectations) { this.expectations = expectations; }
    public String getContext() { return context; }
    public void setContext(String context) { this.context = context; }
    public String getRisks() { return risks; }
    public void setRisks(String risks) { this.risks = risks; }
    public String getAttention() { return attention; }
    public void setAttention(String attention) { this.attention = attention; }
    public Instant getUpdatedAt() { return updatedAt; }
}
