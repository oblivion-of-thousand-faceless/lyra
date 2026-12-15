package app.lyra.kabinet.measure;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * A single completion of a measure (or a request to complete one, while answers = null).
 * filled_by: client | therapist. risk_flag means the risk item is > 0 (PHQ-9 item 9).
 */
@Entity
@Table(name = "measures")
public class Measure {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(nullable = false, length = 30)
    private String instrument;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String answers;
    private Integer score;
    @Column(nullable = false, length = 30)
    private String band = "";
    @Column(name = "risk_flag", nullable = false)
    private boolean riskFlag;
    @Column(name = "filled_by", nullable = false, length = 20)
    private String filledBy = "";
    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt = Instant.now();
    @Column(name = "filled_at")
    private Instant filledAt;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public String getInstrument() { return instrument; }
    public void setInstrument(String v) { instrument = v; }
    public String getAnswers() { return answers; }
    public void setAnswers(String v) { answers = v; }
    public Integer getScore() { return score; }
    public void setScore(Integer v) { score = v; }
    public String getBand() { return band; }
    public void setBand(String v) { band = v; }
    public boolean isRiskFlag() { return riskFlag; }
    public void setRiskFlag(boolean v) { riskFlag = v; }
    public String getFilledBy() { return filledBy; }
    public void setFilledBy(String v) { filledBy = v; }
    public Instant getRequestedAt() { return requestedAt; }
    public Instant getFilledAt() { return filledAt; }
    public void setFilledAt(Instant v) { filledAt = v; }
    public Instant getCreatedAt() { return createdAt; }
    public boolean isPending() { return filledAt == null; }
}
