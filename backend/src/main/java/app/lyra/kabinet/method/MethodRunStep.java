package app.lyra.kabinet.method;

import jakarta.persistence.*;

import java.time.Instant;

/** A materialised step of the day: so the homework is created exactly once, no matter how many times the portal is read. */
@Entity
@Table(name = "method_run_steps")
public class MethodRunStep {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "run_id", nullable = false)
    private Long runId;
    @Column(nullable = false)
    private int day;
    @Column(name = "homework_id")
    private Long homeworkId;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Long getRunId() { return runId; }
    public void setRunId(Long v) { runId = v; }
    public int getDay() { return day; }
    public void setDay(int v) { day = v; }
    public Long getHomeworkId() { return homeworkId; }
    public void setHomeworkId(Long v) { homeworkId = v; }
}
