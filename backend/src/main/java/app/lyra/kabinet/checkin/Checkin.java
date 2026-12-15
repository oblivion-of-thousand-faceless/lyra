package app.lyra.kabinet.checkin;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** A client's mood check-in: 1–5 plus tags (emotions/activities) plus a line of text. Filled in from the portal. */
@Entity
@Table(name = "checkins")
public class Checkin {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(nullable = false)
    private int mood;
    @Column(nullable = false)
    private String note = "";
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String tags = "[]";
    @Column(nullable = false)
    private Instant at = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public int getMood() { return mood; }
    public void setMood(int v) { mood = v; }
    public String getNote() { return note; }
    public void setNote(String v) { note = v; }
    public String getTags() { return tags; }
    public void setTags(String v) { tags = v; }
    public Instant getAt() { return at; }
    public void setAt(Instant v) { at = v; }
}
