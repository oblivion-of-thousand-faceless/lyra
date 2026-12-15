package app.lyra.kabinet.quote;

import jakarta.persistence.*;

import java.time.Instant;

/** What one client thought of one line: kept, or waved away. A second tap replaces the first. */
@Entity
@Table(name = "quote_reactions")
public class QuoteReaction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(name = "quote_code", nullable = false)
    private String quoteCode;
    @Column(nullable = false)
    private String reaction;
    @Column(nullable = false)
    private Instant at = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public String getQuoteCode() { return quoteCode; }
    public void setQuoteCode(String v) { quoteCode = v; }
    public String getReaction() { return reaction; }
    public void setReaction(String v) { reaction = v; }
    public Instant getAt() { return at; }
    public void setAt(Instant v) { at = v; }
}
