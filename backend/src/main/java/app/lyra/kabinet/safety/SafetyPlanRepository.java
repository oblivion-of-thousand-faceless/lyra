package app.lyra.kabinet.safety;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SafetyPlanRepository extends JpaRepository<SafetyPlan, Long> {
    Optional<SafetyPlan> findByClientId(Long clientId);
}
