package app.lyra.kabinet.therapist;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;

public interface TotpRecoveryRepository extends JpaRepository<TotpRecoveryCode, Long> {
    /**
     * The sheet still in play. The hash is salted — the password encoder's, not a bare digest — so a
     * code cannot be looked up by hashing what was typed: each row is checked in turn instead. Ten rows
     * is ten checks, once, at a login that is already asking somebody to read off paper.
     */
    List<TotpRecoveryCode> findAllByTherapistIdAndUsedAtIsNull(Long therapistId);

    long countByTherapistIdAndUsedAtIsNull(Long therapistId);

    void deleteAllByTherapistId(Long therapistId);

    /**
     * Spends one row, and only if it is still unspent: the update is the claim, so two people holding
     * the same sheet cannot both get in with the same line of it.
     */
    @Modifying
    @Query("update TotpRecoveryCode c set c.usedAt = :now where c.id = :id and c.usedAt is null")
    int consume(Long id, Instant now);
}
