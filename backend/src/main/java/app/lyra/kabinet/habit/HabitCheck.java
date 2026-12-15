package app.lyra.kabinet.habit;

import jakarta.persistence.*;

import java.time.LocalDate;

/** A "done" tick for one day. Unique per (habit, day) — tapping again clears it. */
@Entity
@Table(name = "habit_checks")
public class HabitCheck {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "habit_id", nullable = false)
    private Long habitId;
    @Column(nullable = false)
    private LocalDate day;

    public Long getId() { return id; }
    public Long getHabitId() { return habitId; }
    public void setHabitId(Long v) { habitId = v; }
    public LocalDate getDay() { return day; }
    public void setDay(LocalDate v) { day = v; }
}
