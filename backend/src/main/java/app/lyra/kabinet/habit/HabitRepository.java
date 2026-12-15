package app.lyra.kabinet.habit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface HabitRepository extends JpaRepository<Habit, Long> {
    List<Habit> findAllByClientIdOrderByCreatedAtAsc(Long clientId);
    Optional<Habit> findByIdAndTherapistId(Long id, Long therapistId);
    Optional<Habit> findByIdAndClientId(Long id, Long clientId);
    List<Habit> findAllByMethodRunId(Long methodRunId);

    /**
     * Habit completion over 30 days: how many ticks there were and how many were expected.
     * One query for the whole client list — otherwise the feed would issue one query per client.
     */
    @org.springframework.data.jpa.repository.Query(value = """
            select h.client_id,
                   (select count(*) from habit_checks hc
                      join habits h2 on h2.id = hc.habit_id
                     where h2.client_id = h.client_id and h2.archived_at is null
                       and hc.day >= current_date - 30),
                   sum(h.days_per_week * 30.0 / 7)
            from habits h
            where h.client_id in (:ids) and h.archived_at is null
            group by h.client_id
            """, nativeQuery = true)
    List<Object[]> rate30ByClient(java.util.Collection<Long> ids);
}
