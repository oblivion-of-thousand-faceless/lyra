package app.lyra.kabinet.client;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;

import java.time.Instant;
import java.time.LocalDate;

/**
 * A therapist's client. Only the name is required (or a pseudonym — data minimisation).
 * status is the state of therapy; archived_at is kept separate, because "finished" is a fact about the person,
 * while "archived" is about whether to show the record in the list.
 */
@Entity
@Table(name = "clients")
public class Client {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(nullable = false, length = 200)
    private String name;
    /** mindly | in_person | skype | other | '' */
    @Column(nullable = false, length = 20)
    private String channel = "";
    /** active | paused | finished */
    @Column(nullable = false, length = 20)
    private String status = "active";
    @Column(name = "started_on")
    private LocalDate startedOn;
    @Column(nullable = false, length = 100)
    private String rate = "";
    @Column(nullable = false, length = 100)
    private String frequency = "";
    @Column(nullable = false)
    private String note = "";
    @Column(name = "archived_at")
    private Instant archivedAt;

    /** When the work was closed, and what the therapist left the person with. */
    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "closing_note", nullable = false)
    private String closingNote = "";

    @Column(name = "closing_plan", nullable = false)
    private String closingPlan = "";
    /** Tags as a jsonb array of strings: no separate table, because a therapist has dozens of tags, not millions. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private String tags = "[]";
    @Column(nullable = false, length = 254)
    private String email = "";
    @Column(nullable = false, length = 40)
    private String phone = "";
    /** '' | low | medium | high — set by the therapist or by a session/measure */
    @Column(name = "risk_level", nullable = false, length = 10)
    private String riskLevel = "";
    @Column(name = "fee_default", precision = 10, scale = 2)
    private BigDecimal feeDefault;
    @Column(nullable = false, length = 3)
    private String currency = "UAH";
    /** The client's city — only to link them to events by location. Optional. */
    @Column(nullable = false, length = 120)
    private String city = "";
    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode = "UA";
    /** The region code from the RegionLookup table; null if the city is unknown. */
    @Column(name = "region_code", length = 16)
    private String regionCode;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long therapistId) { this.therapistId = therapistId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDate getStartedOn() { return startedOn; }
    public void setStartedOn(LocalDate startedOn) { this.startedOn = startedOn; }
    public String getRate() { return rate; }
    public void setRate(String rate) { this.rate = rate; }
    public String getFrequency() { return frequency; }
    public void setFrequency(String frequency) { this.frequency = frequency; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public Instant getClosedAt() { return closedAt; }
    public void setClosedAt(Instant v) { closedAt = v; }
    public String getClosingNote() { return closingNote; }
    public void setClosingNote(String v) { closingNote = v; }
    public String getClosingPlan() { return closingPlan; }
    public void setClosingPlan(String v) { closingPlan = v; }
    public Instant getArchivedAt() { return archivedAt; }
    public void setArchivedAt(Instant archivedAt) { this.archivedAt = archivedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getTags() { return tags; }
    public void setTags(String tags) { this.tags = tags; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getRiskLevel() { return riskLevel; }
    public void setRiskLevel(String riskLevel) { this.riskLevel = riskLevel; }
    public BigDecimal getFeeDefault() { return feeDefault; }
    public void setFeeDefault(BigDecimal feeDefault) { this.feeDefault = feeDefault; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String countryCode) { this.countryCode = countryCode; }
    public String getRegionCode() { return regionCode; }
    public void setRegionCode(String regionCode) { this.regionCode = regionCode; }
}
