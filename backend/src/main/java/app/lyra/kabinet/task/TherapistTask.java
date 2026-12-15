package app.lyra.kabinet.task;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;

/** One line the therapist wants to do on a day. See V28. */
@Entity
@Table(name = "therapist_tasks")
public class TherapistTask {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(nullable = false, length = 400)
    private String text;
    @Column(name = "due_on")
    private LocalDate dueOn;
    @Column(name = "done_at")
    private Instant doneAt;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public String getText() { return text; }
    public void setText(String v) { text = v; }
    public LocalDate getDueOn() { return dueOn; }
    public void setDueOn(LocalDate v) { dueOn = v; }
    public Instant getDoneAt() { return doneAt; }
    public void setDoneAt(Instant v) { doneAt = v; }
    public Instant getCreatedAt() { return createdAt; }
}
