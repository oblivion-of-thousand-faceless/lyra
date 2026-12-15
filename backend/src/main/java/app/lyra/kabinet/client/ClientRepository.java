package app.lyra.kabinet.client;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ClientRepository extends JpaRepository<Client, Long> {

    List<Client> findAllByTherapistIdAndArchivedAtIsNull(Long therapistId);
    List<Client> findAllByTherapistIdAndArchivedAtIsNotNull(Long therapistId);
    Optional<Client> findByIdAndTherapistId(Long id, Long therapistId);

    /**
     * The client's last action in the portal: a check-in, a journal entry, a completed homework item, a habit tick.
     * One query for the whole list; epoch means "no action ever".
     */
    @org.springframework.data.jpa.repository.Query(value = """
            select c.id, greatest(
                coalesce((select max(x.at) from checkins x where x.client_id = c.id), to_timestamp(0)),
                coalesce((select max(x.at) from journal_entries x where x.client_id = c.id), to_timestamp(0)),
                coalesce((select max(x.done_at) from homework x where x.client_id = c.id and x.done_by = 'client'), to_timestamp(0)),
                coalesce((select max(hc.day)::timestamptz from habit_checks hc join habits h on h.id = hc.habit_id where h.client_id = c.id), to_timestamp(0)),
                coalesce((select max(x.filled_at) from measures x where x.client_id = c.id and x.filled_by = 'client'), to_timestamp(0)),
                coalesce((select max(gu.at) from goal_updates gu join goals g on g.id = gu.goal_id where g.client_id = c.id and gu.rated_by = 'client'), to_timestamp(0)))
            from clients c where c.id in (:ids)
            """, nativeQuery = true)
    List<Object[]> portalActivityByClient(java.util.Collection<Long> ids);
}
