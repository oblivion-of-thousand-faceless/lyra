package app.lyra.kabinet.session;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A session with a client. raw_notes is what the therapist dictated; protocol is the result
 * after their edits; protocol_generated is what the system produced, as is. All three are
 * kept: the therapist has to be able to see what a conclusion was drawn from.
 * The protocol is a JSON string (jsonb in the database), a map of six keys — see common.Protocol.
 */
@Entity
@Table(name = "sessions")
public class TherapySession {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(name = "held_on", nullable = false)
    private LocalDate heldOn;
    @Column(name = "duration_min")
    private Integer durationMin;
    @Column(name = "raw_notes", nullable = false)
    private String rawNotes = "";
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String protocol;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "protocol_generated", columnDefinition = "jsonb")
    private String protocolGenerated;
    /** llm | heuristic | '' */
    @Column(name = "protocol_source", nullable = false, length = 20)
    private String protocolSource = "";
    /** protocol | soap | dap | birp — the set of sections in protocol/protocol_generated */
    @Column(nullable = false, length = 20)
    private String template = "protocol";
    /** '' | low | medium | high */
    @Column(name = "risk_level", nullable = false, length = 10)
    private String riskLevel = "";
    @Column(name = "risk_note", nullable = false)
    private String riskNote = "";
    @Column(precision = 10, scale = 2)
    private BigDecimal fee;
    @Column(name = "paid_at")
    private Instant paidAt;
    /** How much the therapist actually received for the session. Empty until a payment is recorded. */
    @Column(name = "paid_amount", precision = 10, scale = 2)
    private BigDecimal paidAmount;
    @Column(name = "started_at")
    private Instant startedAt;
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
    public LocalDate getHeldOn() { return heldOn; }
    public void setHeldOn(LocalDate heldOn) { this.heldOn = heldOn; }
    public Integer getDurationMin() { return durationMin; }
    public void setDurationMin(Integer durationMin) { this.durationMin = durationMin; }
    public String getRawNotes() { return rawNotes; }
    public void setRawNotes(String rawNotes) { this.rawNotes = rawNotes; }
    public String getProtocol() { return protocol; }
    public void setProtocol(String protocol) { this.protocol = protocol; }
    public String getProtocolGenerated() { return protocolGenerated; }
    public void setProtocolGenerated(String protocolGenerated) { this.protocolGenerated = protocolGenerated; }
    public String getProtocolSource() { return protocolSource; }
    public void setProtocolSource(String protocolSource) { this.protocolSource = protocolSource; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getTemplate() { return template; }
    public void setTemplate(String template) { this.template = template; }
    public String getRiskLevel() { return riskLevel; }
    public void setRiskLevel(String riskLevel) { this.riskLevel = riskLevel; }
    public String getRiskNote() { return riskNote; }
    public void setRiskNote(String riskNote) { this.riskNote = riskNote; }
    public BigDecimal getFee() { return fee; }
    public void setFee(BigDecimal fee) { this.fee = fee; }
    public Instant getPaidAt() { return paidAt; }
    public void setPaidAt(Instant paidAt) { this.paidAt = paidAt; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public void setPaidAmount(BigDecimal paidAmount) { this.paidAmount = paidAmount; }
    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
}
