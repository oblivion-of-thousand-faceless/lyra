package app.lyra.kabinet.goal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GoalUpdateRepository extends JpaRepository<GoalUpdate, Long> {
    List<GoalUpdate> findAllByGoalIdOrderByAtAsc(Long goalId);
    List<GoalUpdate> findAllByGoalIdInOrderByAtAsc(List<Long> goalIds);
    List<GoalUpdate> findAllBySessionId(Long sessionId);
}
