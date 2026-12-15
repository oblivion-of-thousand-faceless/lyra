package app.lyra.kabinet.method;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MethodRunRepository extends JpaRepository<MethodRun, Long> {
    List<MethodRun> findAllByClientIdOrderByCreatedAtDesc(Long clientId);
    List<MethodRun> findAllByClientIdAndStatus(Long clientId, String status);
    List<MethodRun> findAllByStatus(String status);
    Optional<MethodRun> findByIdAndTherapistId(Long id, Long therapistId);
    long countByMethodIdAndTherapistId(Long methodId, Long therapistId);
}
