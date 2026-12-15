package app.lyra.kabinet.app;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** The connection of one client to one external app. */
@Entity
@Table(name = "client_apps")
public class ClientApp {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(name = "app_code", nullable = false, length = 40)
    private String appCode;
    @Column(nullable = false, length = 80)
    private String space = "";
    @Column(nullable = false)
    private String url = "";
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @Column(name = "revoked_at")
    private Instant revokedAt;
    /** The latest state of the program, exactly as the app returned it */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String progress;
    @Column(name = "checked_at")
    private Instant checkedAt;
    /** The client took the space over: it is theirs now, whatever happens to the therapy. */
    @Column(name = "kept_at")
    private Instant keptAt;

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public String getAppCode() { return appCode; }
    public void setAppCode(String v) { appCode = v; }
    public String getSpace() { return space; }
    public void setSpace(String v) { space = v; }
    public String getUrl() { return url; }
    public void setUrl(String v) { url = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public void setRevokedAt(Instant v) { revokedAt = v; }
    public String getProgress() { return progress; }
    public void setProgress(String v) { progress = v; }
    public Instant getCheckedAt() { return checkedAt; }
    public void setCheckedAt(Instant v) { checkedAt = v; }
    public Instant getKeptAt() { return keptAt; }
    public void setKeptAt(Instant v) { keptAt = v; }
}
