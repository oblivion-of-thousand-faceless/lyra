package app.lyra.kabinet.homework;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface HomeworkRepository extends JpaRepository<Homework, Long> {
    List<Homework> findAllByClientId(Long clientId);
    List<Homework> findAllBySessionId(Long sessionId);
    Optional<Homework> findByIdAndTherapistId(Long id, Long therapistId);
    Optional<Homework> findByIdAndClientId(Long id, Long clientId);
    long countByClientIdAndDoneAtIsNull(Long clientId);
    @org.springframework.data.jpa.repository.Query("select h.clientId, count(h) from Homework h where h.clientId in :ids and h.doneAt is null group by h.clientId")
    List<Object[]> openCountByClient(java.util.Collection<Long> ids);
    /** The same, for a named set of clients: one card must not read the whole practice. */
    @org.springframework.data.jpa.repository.Query("select h from Homework h where h.clientId in :ids and (h.doneAt is null or h.doneAt >= :since)")
    List<Homework> openOrDoneSinceFor(java.util.Collection<Long> ids, java.time.Instant since);
}
