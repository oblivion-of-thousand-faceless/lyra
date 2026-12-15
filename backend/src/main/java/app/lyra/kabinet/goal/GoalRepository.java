package app.lyra.kabinet.goal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GoalRepository extends JpaRepository<Goal, Long> {
    List<Goal> findAllByClientIdOrderByStatusAscCreatedAtAsc(Long clientId);
    Optional<Goal> findByIdAndTherapistId(Long id, Long therapistId);
}
