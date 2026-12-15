package app.lyra.kabinet.session;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;

public interface AiUsageRepository extends JpaRepository<AiUsage, Long> {
    @Query("select coalesce(sum(u.costUsd), 0) from AiUsage u where u.therapistId = :therapistId and u.createdAt >= :since")
    double spentSince(Long therapistId, Instant since);
}
