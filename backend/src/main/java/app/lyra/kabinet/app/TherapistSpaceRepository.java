package app.lyra.kabinet.app;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TherapistSpaceRepository extends JpaRepository<TherapistSpace, Long> {
    Optional<TherapistSpace> findByTherapistIdAndAppCode(Long therapistId, String appCode);
}
