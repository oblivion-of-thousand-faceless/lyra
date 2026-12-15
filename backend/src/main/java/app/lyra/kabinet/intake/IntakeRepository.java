package app.lyra.kabinet.intake;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IntakeRepository extends JpaRepository<Intake, Long> {
    Optional<Intake> findByClientId(Long clientId);
}
