package app.lyra.kabinet.session;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * The AI spend log. The limit of $2 per therapist per month is the unit-economics boundary
 * (the PLATO mistake in the vault): every call is recorded here with an estimated cost.
 */
@Entity
@Table(name = "ai_usage")
public class AiUsage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    /** null for system spend (news translation): scope=system. */
    @Column(name = "therapist_id")
    private Long therapistId;
    @Column(name = "session_id")
    private Long sessionId;
    @Column(nullable = false, length = 80)
    private String model;
    @Column(name = "input_tokens", nullable = false)
    private int inputTokens;
    @Column(name = "output_tokens", nullable = false)
    private int outputTokens;
    @Column(name = "cost_usd", nullable = false)
    private double costUsd;
    /** therapist | system — so that the $2 limit counts only the therapist's own spend. */
    @Column(nullable = false, length = 20)
    private String scope = "therapist";
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public AiUsage() {}

    public AiUsage(Long therapistId, Long sessionId, String model, int inputTokens, int outputTokens, double costUsd) {
        this.therapistId = therapistId;
        this.sessionId = sessionId;
        this.model = model;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
        this.costUsd = costUsd;
    }

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public Long getSessionId() { return sessionId; }
    public String getModel() { return model; }
    public int getInputTokens() { return inputTokens; }
    public int getOutputTokens() { return outputTokens; }
    public double getCostUsd() { return costUsd; }
    public String getScope() { return scope; }
    public void setScope(String scope) { this.scope = scope; }
    public Instant getCreatedAt() { return createdAt; }
}
