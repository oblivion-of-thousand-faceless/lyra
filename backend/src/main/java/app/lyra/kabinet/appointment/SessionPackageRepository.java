package app.lyra.kabinet.appointment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SessionPackageRepository extends JpaRepository<SessionPackage, Long> {
    List<SessionPackage> findAllByClientIdOrderByCreatedAtDesc(Long clientId);
    Optional<SessionPackage> findByIdAndTherapistId(Long id, Long therapistId);
}
