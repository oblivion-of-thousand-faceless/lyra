package app.lyra.kabinet.task;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TherapistTaskRepository extends JpaRepository<TherapistTask, Long> {
    Optional<TherapistTask> findByIdAndTherapistId(Long id, Long therapistId);
    /** Everything still open, and what was closed lately: the list, not the archive. */
    @Query("select t from TherapistTask t where t.therapistId = :owner and (t.doneAt is null or t.doneAt >= :since) order by t.dueOn asc nulls last, t.createdAt asc")
    List<TherapistTask> current(Long owner, Instant since);
}
