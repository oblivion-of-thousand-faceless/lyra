package app.lyra.kabinet.person;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MergeCodeRepository extends JpaRepository<MergeCode, Long> {
    /** Only a code that is unused, unexpired and not yet worn out by guessing can match. */
    Optional<MergeCode> findFirstByCodeHashAndUsedAtIsNullAndExpiresAtAfterAndAttemptsLessThan(
            String codeHash, Instant now, int maxAttempts);

    List<MergeCode> findAllByClientIdAndUsedAtIsNullAndExpiresAtAfter(Long clientId, Instant now);

    /**
     * Wearing down the code that was actually named, in a statement of its own: reading the row and
     * saving it back counted nothing, because the call that made the guess ends in a refusal more
     * often than not and a refusal rolls its own writes back.
     *
     * Deliberately only the named code. Counting against *every* live code would mean five wrong
     * guesses anywhere in the system killed every pairing in it — a denial of service dressed as a
     * safety measure. Guessing at random is stopped by the size of the keyspace and by the throttle.
     */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query(
            "update MergeCode m set m.attempts = m.attempts + 1 where m.codeHash = :hash and m.usedAt is null")
    int countAttempt(String hash);

    /**
     * Spending the code, in one statement that both checks and consumes.
     *
     * Reading the row and writing `used_at` twenty-five lines later left a window: two calls with the
     * same live code both saw `used_at is null`, both attached, and a code documented as one-use linked
     * a third card. A rowcount of 1 is the proof that this caller, and no other, got it.
     */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @org.springframework.data.jpa.repository.Query("update MergeCode m set m.usedAt = :now"
            + " where m.codeHash = :hash and m.usedAt is null and m.expiresAt > :now and m.attempts < :maxAttempts")
    int consume(String hash, Instant now, int maxAttempts);

    Optional<MergeCode> findFirstByCodeHashOrderByIdDesc(String codeHash);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("delete from MergeCode m where m.expiresAt < :when")
    void purgeExpired(Instant when);
}
