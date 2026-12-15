package app.lyra.kabinet.method;

import jakarta.persistence.*;

import java.time.Instant;

/** A method from the catalogue: a marathon, an exercise or a protocol with day-by-day steps (content jsonb). */
@Entity
@Table(name = "methods")
public class Method {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 40)
    private String code;
    /** null — a method from the LYRA catalogue; otherwise this therapist's own method */
    @Column(name = "therapist_id")
    private Long therapistId;
    /** the catalogue method this one was copied from (for a future "update from the original") */
    @Column(name = "copied_from")
    private Long copiedFrom;
    @Column(nullable = false, length = 20)
    private String kind = "marathon";
    @Column(name = "title_uk", nullable = false)
    private String titleUk;
    @Column(name = "title_en", nullable = false)
    private String titleEn;
    @Column(name = "summary_uk", nullable = false)
    private String summaryUk = "";
    @Column(name = "summary_en", nullable = false)
    private String summaryEn = "";
    @Column(nullable = false)
    private int days;
    /** a jsonb string: {"habits":[...], "steps":[{"day":1,"kind":"homework","title_uk":..,"text_uk":..,"title_en":..,"text_en":..}]} */
    @Column(nullable = false, columnDefinition = "jsonb")
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    private String content = "{}";
    @Column(name = "price_cents", nullable = false)
    private int priceCents;
    @Column(nullable = false, length = 3)
    private String currency = "UAH";
    @Column(nullable = false, length = 120)
    private String author = "";

    /** Not empty — the method is delivered by this companion app, and LYRA only connects the client to it. */
    @Column(name = "app_code", nullable = false)
    private String appCode = "";
    @Column(nullable = false)
    private boolean published = true;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getCopiedFrom() { return copiedFrom; }
    public void setCopiedFrom(Long v) { copiedFrom = v; }
    public String getCode() { return code; }
    public void setCode(String v) { code = v; }
    public String getKind() { return kind; }
    public void setKind(String v) { kind = v; }
    public String getTitleUk() { return titleUk; }
    public void setTitleUk(String v) { titleUk = v; }
    public String getTitleEn() { return titleEn; }
    public void setTitleEn(String v) { titleEn = v; }
    public String getSummaryUk() { return summaryUk; }
    public void setSummaryUk(String v) { summaryUk = v; }
    public String getSummaryEn() { return summaryEn; }
    public void setSummaryEn(String v) { summaryEn = v; }
    public int getDays() { return days; }
    public void setDays(int v) { days = v; }
    public String getContent() { return content; }
    public void setContent(String v) { content = v; }
    public int getPriceCents() { return priceCents; }
    public void setPriceCents(int v) { priceCents = v; }
    public String getCurrency() { return currency; }
    public void setCurrency(String v) { currency = v; }
    public String getAuthor() { return author; }
    public void setAuthor(String v) { author = v; }
    public String getAppCode() { return appCode; }
    public void setAppCode(String v) { appCode = v; }
    public boolean isPublished() { return published; }
    public void setPublished(boolean v) { published = v; }
    public Instant getCreatedAt() { return createdAt; }
}
