package app.lyra.kabinet.feed;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * An event tied to a location: an air raid alert, a natural disaster. No link to a client at all:
 * the matching goes through region_code in the feed query, so this table holds no personal data.
 */
@Entity
@Table(name = "region_events")
public class RegionEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 20)
    private String source;
    @Column(name = "external_id", nullable = false, length = 120)
    private String externalId;
    @Column(name = "region_code", length = 16)
    private String regionCode;
    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode = "UA";
    @Column(nullable = false, length = 40)
    private String kind;
    @Column(nullable = false)
    private String title = "";
    @Column(nullable = false, length = 10)
    private String severity = "";
    @Column(name = "started_at", nullable = false)
    private Instant startedAt = Instant.now();
    @Column(name = "ended_at")
    private Instant endedAt;
    @JdbcTypeCode(SqlTypes.JSON)
    private String payload;
    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt = Instant.now();

    public Long getId() { return id; }
    public String getSource() { return source; }
    public void setSource(String v) { source = v; }
    public String getExternalId() { return externalId; }
    public void setExternalId(String v) { externalId = v; }
    public String getRegionCode() { return regionCode; }
    public void setRegionCode(String v) { regionCode = v; }
    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String v) { countryCode = v; }
    public String getKind() { return kind; }
    public void setKind(String v) { kind = v; }
    public String getTitle() { return title; }
    public void setTitle(String v) { title = v; }
    public String getSeverity() { return severity; }
    public void setSeverity(String v) { severity = v; }
    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant v) { startedAt = v; }
    public Instant getEndedAt() { return endedAt; }
    public void setEndedAt(Instant v) { endedAt = v; }
    public String getPayload() { return payload; }
    public void setPayload(String v) { payload = v; }
    public Instant getFetchedAt() { return fetchedAt; }
    public void setFetchedAt(Instant v) { fetchedAt = v; }
}
