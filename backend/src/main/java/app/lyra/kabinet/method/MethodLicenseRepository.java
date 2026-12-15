package app.lyra.kabinet.method;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MethodLicenseRepository extends JpaRepository<MethodLicense, Long> {
    List<MethodLicense> findAllByTherapistId(Long therapistId);
    Optional<MethodLicense> findByTherapistIdAndMethodId(Long therapistId, Long methodId);
}
