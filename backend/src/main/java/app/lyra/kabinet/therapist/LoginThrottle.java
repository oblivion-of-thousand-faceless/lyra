package app.lyra.kabinet.therapist;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A ceiling on guessing: a password, a second factor, a reset request.
 *
 * <p>Two keys, and both have to be under the limit. The pair (email, address) was the only one, and half
 * of it is the caller's own address — which a caller rotates for free. Against the one attacker this
 * exists to stop (somebody who already has the password and is guessing the six digits of the second
 * factor) that ceiling was no ceiling at all: rotate the source, and the counter starts again. The
 * contract states the rule about `PortalThrottle` and never applied it here.
 *
 * <p>So the account itself is counted too, and tighter: a person mistypes their own password a few
 * times, an attacker needs thousands of tries to be worth anything. The account bucket is deliberately
 * not reset by a success on another address, or one guess in ten would clear the counter.
 *
 * <p>Kept in process memory — enough for a single instance; when scaling out this moves to Redis and the
 * interface stays. Expired buckets are swept, because the keys are chosen by whoever is calling: an
 * address, an email address that need not exist. A map that only ever grows is a way in of its own.
 */
@Component
public class LoginThrottle {
    static final int MAX_FAILURES = 10;
    /** What one account tolerates per window, however many addresses the tries come from. */
    static final int MAX_PER_ACCOUNT = 25;
    static final Duration WINDOW = Duration.ofMinutes(15);
    private static final int MAX_KEYS = 50_000;

    private record Bucket(int failures, Instant windowStart) {}

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public boolean isBlocked(String key) {
        return count(key) >= MAX_FAILURES;
    }

    /** The same question for the account as a whole — the half of the key nobody else controls. */
    public boolean isAccountBlocked(String account) {
        return count("acct|" + account) >= MAX_PER_ACCOUNT;
    }

    private int count(String key) {
        Bucket b = buckets.get(key);
        if (b == null) return 0;
        if (b.windowStart().plus(WINDOW).isBefore(Instant.now())) {
            buckets.remove(key);
            return 0;
        }
        return b.failures();
    }

    public void recordFailure(String key) {
        sweep();
        buckets.compute(key, (k, b) -> {
            Instant now = Instant.now();
            if (b == null || b.windowStart().plus(WINDOW).isBefore(now)) return new Bucket(1, now);
            return new Bucket(b.failures() + 1, b.windowStart());
        });
    }

    /** One failure counted against both keys: the caller's address and the account being guessed at. */
    public void recordFailure(String key, String account) {
        recordFailure(key);
        recordFailure("acct|" + account);
    }

    public void reset(String key) {
        buckets.remove(key);
    }

    /**
     * Forgets what has expired. Nothing else does: `isBlocked` only ever removed the key it was asked
     * about, and the paths that matter — a reset request, a login for an address that does not exist —
     * take their key from the caller, so a map that is never swept grows with every request, forever.
     */
    private void sweep() {
        if (buckets.size() < MAX_KEYS) return;
        var now = Instant.now();
        buckets.entrySet().removeIf(e -> e.getValue().windowStart().plus(WINDOW).isBefore(now));
        if (buckets.size() >= MAX_KEYS) buckets.clear();   // a brake may forget; it may not run us out of memory
    }
}
