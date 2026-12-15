package app.lyra.kabinet.method;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MethodRunStepRepository extends JpaRepository<MethodRunStep, Long> {
    List<MethodRunStep> findAllByRunId(Long runId);
}
