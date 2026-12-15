package app.lyra.kabinet.therapist;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** The owner of the practice. Every row of data in the database is tied to a therapist_id. */
@Entity
@Table(name = "therapists")
public class Therapist {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 254)
    private String email;
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;
    @Column(nullable = false, length = 200)
    private String name = "";
    /** The language the therapist wants to see the generated protocol in: uk | en. */
    @Column(nullable = false, length = 5)
    private String lang = "uk";
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @Column(name = "last_login_at")
    private Instant lastLoginAt;
    /** The therapist's settings in a single jsonb: working hours, rate, template, theme — see settings/SettingsService. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private String settings = "{}";
    @Column(name = "totp_secret", length = 64)
    private String totpSecret;
    @Column(name = "totp_enabled_at")
    private Instant totpEnabledAt;
    /** When this account last loaded the demo — the shared feed rows belong to whoever did. */
    @Column(name = "demo_seeded_at")
    private Instant demoSeededAt;
    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    public Long getId() { return id; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getLang() { return lang; }
    public void setLang(String lang) { this.lang = lang; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getLastLoginAt() { return lastLoginAt; }
    public void setLastLoginAt(Instant lastLoginAt) { this.lastLoginAt = lastLoginAt; }
    public String getSettings() { return settings; }
    public void setSettings(String settings) { this.settings = settings; }
    public String getTotpSecret() { return totpSecret; }
    public void setTotpSecret(String totpSecret) { this.totpSecret = totpSecret; }
    public Instant getDemoSeededAt() { return demoSeededAt; }
    public void setDemoSeededAt(Instant v) { demoSeededAt = v; }
    public Instant getTotpEnabledAt() { return totpEnabledAt; }
    public void setTotpEnabledAt(Instant totpEnabledAt) { this.totpEnabledAt = totpEnabledAt; }
    public boolean isTotpEnabled() { return totpEnabledAt != null && totpSecret != null; }
    public Instant getEmailVerifiedAt() { return emailVerifiedAt; }
    public void setEmailVerifiedAt(Instant emailVerifiedAt) { this.emailVerifiedAt = emailVerifiedAt; }
}
