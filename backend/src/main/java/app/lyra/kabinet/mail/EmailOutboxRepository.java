package app.lyra.kabinet.mail;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface EmailOutboxRepository extends JpaRepository<EmailOutbox, Long> {
    /** Queued and due: a message that failed waits out its backoff before the next attempt. */
    List<EmailOutbox> findTop50ByStatusAndNextTryAtLessThanEqualOrderByCreatedAtAsc(String status, Instant due);
    List<EmailOutbox> findAllByToEmailOrderByCreatedAtDesc(String toEmail);
}
