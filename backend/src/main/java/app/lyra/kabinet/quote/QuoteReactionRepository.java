package app.lyra.kabinet.quote;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuoteReactionRepository extends JpaRepository<QuoteReaction, Long> {
    List<QuoteReaction> findAllByClientIdOrderByAtAscIdAsc(Long clientId);
}
