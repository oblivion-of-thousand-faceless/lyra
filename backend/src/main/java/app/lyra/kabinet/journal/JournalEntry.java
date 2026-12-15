package app.lyra.kabinet.journal;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * A client's journal entry. kind: journal (free text) | thought (a CBT thought record, structured in fields)
 * | gratitude (three good things). private=true means the therapist does not see it at all (trust matters more than data).
 */
@Entity
@Table(name = "journal_entries")
public class JournalEntry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(nullable = false, length = 20)
    private String kind = "journal";
    @Column(nullable = false)
    private String text = "";
    private Integer mood;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String tags = "[]";
    @JdbcTypeCode(SqlTypes.JSON)
    private String fields;
    @Column(name = "private", nullable = false)
    private boolean privateEntry = false;
    @Column(nullable = false)
    private Instant at = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public String getKind() { return kind; }
    public void setKind(String v) { kind = v; }
    public String getText() { return text; }
    public void setText(String v) { text = v; }
    public Integer getMood() { return mood; }
    public void setMood(Integer v) { mood = v; }
    public String getTags() { return tags; }
    public void setTags(String v) { tags = v; }
    public String getFields() { return fields; }
    public void setFields(String v) { fields = v; }
    public boolean isPrivateEntry() { return privateEntry; }
    public void setPrivateEntry(boolean v) { privateEntry = v; }
    public Instant getAt() { return at; }
    public void setAt(Instant v) { at = v; }
}
