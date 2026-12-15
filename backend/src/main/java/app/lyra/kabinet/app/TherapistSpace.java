package app.lyra.kabinet.app;

import jakarta.persistence.*;

import java.time.Instant;

/** The therapist's own space in an app. See V29. */
@Entity
@Table(name = "therapist_spaces")
public class TherapistSpace {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "app_code", nullable = false, length = 40)
    private String appCode;
    @Column(nullable = false, length = 80)
    private String space;
    @Column(nullable = false)
    private String url;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public String getAppCode() { return appCode; }
    public void setAppCode(String v) { appCode = v; }
    public String getSpace() { return space; }
    public void setSpace(String v) { space = v; }
    public String getUrl() { return url; }
    public void setUrl(String v) { url = v; }
    public Instant getCreatedAt() { return createdAt; }
}
