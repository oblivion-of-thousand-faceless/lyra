package app.lyra.kabinet.checkin;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CheckinRepository extends JpaRepository<Checkin, Long> {
    Optional<Checkin> findByIdAndClientId(Long id, Long clientId);

    List<Checkin> findAllByClientIdAndAtGreaterThanEqualOrderByAtAsc(Long clientId, Instant since);
    List<Checkin> findAllByClientIdOrderByAtDesc(Long clientId);
    Optional<Checkin> findFirstByClientIdOrderByAtDesc(Long clientId);
    List<Checkin> findTop3ByClientIdOrderByAtDesc(Long clientId);
    /** The last three check-ins of every client in a single query (window function). */
    @org.springframework.data.jpa.repository.Query(value = "select * from (select c.*, row_number() over (partition by client_id order by at desc) as rn from checkins c where client_id in (:ids)) x where rn <= 3 order by client_id, at desc", nativeQuery = true)
    List<Checkin> lastThreeByClient(java.util.Collection<Long> ids);
    List<Checkin> findAllByClientIdInAndAtGreaterThanEqualOrderByAtDesc(java.util.Collection<Long> clientIds, Instant since);

    /** The last n check-ins of every client: the "low mood in a row" threshold is configurable. */
    @org.springframework.data.jpa.repository.Query(value = "select * from (select c.*, row_number() over (partition by client_id order by at desc) as rn from checkins c where client_id in (:ids)) x where rn <= :n order by client_id, at desc", nativeQuery = true)
    List<Checkin> lastNByClient(java.util.Collection<Long> ids, int n);
}
