package app.lyra.kabinet.feed;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.LocalDate;

/** A professional news item. Shared by all therapists: collection and translation happen once a day for the whole product. */
@Entity
@Table(name = "news_items")
public class NewsItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 40)
    private String source;
    @Column(nullable = false)
    private String url;
    @Column(nullable = false)
    private String title;
    @Column(name = "summary_uk", nullable = false)
    private String summaryUk = "";
    @Column(name = "summary_en", nullable = false)
    private String summaryEn = "";
    @Column(name = "published_at", nullable = false)
    private Instant publishedAt = Instant.now();
    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt = Instant.now();
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String tags = "[]";
    @Column(nullable = false)
    private int score;
    /** The day this item made it into the pick. null — still in the queue. */
    @Column(name = "picked_on")
    private LocalDate pickedOn;

    public Long getId() { return id; }
    public String getSource() { return source; }
    public void setSource(String v) { source = v; }
    public String getUrl() { return url; }
    public void setUrl(String v) { url = v; }
    public String getTitle() { return title; }
    public void setTitle(String v) { title = v; }
    public String getSummaryUk() { return summaryUk; }
    public void setSummaryUk(String v) { summaryUk = v; }
    public String getSummaryEn() { return summaryEn; }
    public void setSummaryEn(String v) { summaryEn = v; }
    public Instant getPublishedAt() { return publishedAt; }
    public void setPublishedAt(Instant v) { publishedAt = v; }
    public Instant getFetchedAt() { return fetchedAt; }
    public void setFetchedAt(Instant v) { fetchedAt = v; }
    public String getTags() { return tags; }
    public void setTags(String v) { tags = v; }
    public int getScore() { return score; }
    public void setScore(int v) { score = v; }
    public LocalDate getPickedOn() { return pickedOn; }
    public void setPickedOn(LocalDate v) { pickedOn = v; }
}
