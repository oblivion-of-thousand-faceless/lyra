package app.lyra.kabinet.goal;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "goal_updates")
public class GoalUpdate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "goal_id", nullable = false)
    private Long goalId;
    @Column(name = "session_id")
    private Long sessionId;
    @Column(nullable = false)
    private int score;
    @Column(nullable = false)
    private String note = "";
    @Column(nullable = false)
    private Instant at = Instant.now();
    @Column(name = "rated_by", nullable = false, length = 20)
    private String by = "therapist";

    public Long getId() { return id; }
    public Long getGoalId() { return goalId; }
    public void setGoalId(Long v) { goalId = v; }
    public Long getSessionId() { return sessionId; }
    public void setSessionId(Long v) { sessionId = v; }
    public int getScore() { return score; }
    public void setScore(int v) { score = v; }
    public String getNote() { return note; }
    public void setNote(String v) { note = v; }
    public Instant getAt() { return at; }
    public String getBy() { return by; }
    public void setBy(String v) { by = v; }
    public void setAt(Instant v) { at = v; }
}
