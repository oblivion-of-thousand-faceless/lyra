package app.lyra.kabinet.person;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counting a guess at a pairing code.
 *
 * In a transaction of its own, because the call that made the guess ends in a refusal more often than
 * not — and a refusal rolls back everything it is part of, including the count. A wear counter that
 * only survives success is not a wear counter.
 */
@Component
public class MergeAttempts {
    private final MergeCodeRepository codes;

    public MergeAttempts(MergeCodeRepository codes) {
        this.codes = codes;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void countOne(String hash) {
        codes.countAttempt(hash);
    }
}
