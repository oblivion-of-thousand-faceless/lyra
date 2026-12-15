package app.lyra.kabinet.method;

import jakarta.persistence.*;

import java.time.Instant;

/** A therapist's access to a paid method: requested → granted. Payment will live here later. */
@Entity
@Table(name = "method_licenses")
public class MethodLicense {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "method_id", nullable = false)
    private Long methodId;
    @Column(nullable = false, length = 20)
    private String status = "requested";
    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt = Instant.now();
    @Column(name = "granted_at")
    private Instant grantedAt;

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getMethodId() { return methodId; }
    public void setMethodId(Long v) { methodId = v; }
    public String getStatus() { return status; }
    public void setStatus(String v) { status = v; }
    public Instant getRequestedAt() { return requestedAt; }
    public Instant getGrantedAt() { return grantedAt; }
    public void setGrantedAt(Instant v) { grantedAt = v; }
}
