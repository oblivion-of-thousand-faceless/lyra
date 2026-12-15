package app.lyra.kabinet.intake;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ConsentRepository extends JpaRepository<Consent, Long> {
    List<Consent> findAllByClientIdOrderByGrantedAtDescIdDesc(Long clientId);
    Optional<Consent> findByIdAndTherapistId(Long id, Long therapistId);
}
