package app.lyra.kabinet.journal;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface JournalRepository extends JpaRepository<JournalEntry, Long> {
    List<JournalEntry> findAllByClientIdAndAtGreaterThanEqualOrderByAtDesc(Long clientId, Instant since);
    List<JournalEntry> findAllByClientIdAndPrivateEntryFalseOrderByAtDesc(Long clientId);
    List<JournalEntry> findAllByClientIdInAndPrivateEntryFalseAndAtGreaterThanEqualOrderByAtDesc(java.util.Collection<Long> clientIds, Instant since);
    Optional<JournalEntry> findByIdAndClientId(Long id, Long clientId);
}
