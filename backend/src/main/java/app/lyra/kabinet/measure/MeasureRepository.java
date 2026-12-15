package app.lyra.kabinet.measure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MeasureRepository extends JpaRepository<Measure, Long> {
    List<Measure> findAllByClientIdOrderByRequestedAtDesc(Long clientId);
    List<Measure> findAllByClientIdAndFilledAtIsNullOrderByRequestedAtAsc(Long clientId);
    Optional<Measure> findByIdAndTherapistId(Long id, Long therapistId);
    Optional<Measure> findByIdAndClientId(Long id, Long clientId);
    Optional<Measure> findFirstByClientIdAndFilledAtIsNotNullOrderByFilledAtDesc(Long clientId);
    long countByClientIdAndFilledAtIsNull(Long clientId);
    @Query("select m.clientId, count(m) from Measure m where m.clientId in :ids and m.filledAt is null group by m.clientId")
    List<Object[]> pendingCountByClient(java.util.Collection<Long> ids);
    /** The latest completed measure of every client — DISTINCT ON over the (client_id, filled_at) index. */
    @Query(value = "select distinct on (client_id) * from measures where client_id in (:ids) and filled_at is not null order by client_id, filled_at desc", nativeQuery = true)
    List<Measure> lastFilledByClient(java.util.Collection<Long> ids);


    @Query("select m from Measure m where m.clientId in :ids and m.filledAt >= :since order by m.filledAt desc")
    List<Measure> filledSinceFor(java.util.Collection<Long> ids, Instant since);
}
