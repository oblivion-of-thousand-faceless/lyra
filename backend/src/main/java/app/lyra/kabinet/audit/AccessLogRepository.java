package app.lyra.kabinet.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AccessLogRepository extends JpaRepository<AccessLog, Long> {
    /** The screen shows the last two hundred. `access_log` is append-only and never pruned, so the
     *  ceiling belongs in the query — reading a whole record's history into the JVM to then drop all
     *  but two hundred rows grows for the life of that record. */
    List<AccessLog> findTop200ByClientIdOrderByAtDesc(Long clientId);
}
