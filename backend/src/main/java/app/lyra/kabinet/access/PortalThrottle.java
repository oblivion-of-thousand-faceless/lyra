package app.lyra.kabinet.access;

import app.lyra.kabinet.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A ceiling on what one magic link can do per hour.
 *
 * The portal is deliberately without a password: a link is the whole credential, and every write it
 * can reach is therefore reachable by anyone who has ever had that link. That is an acceptable trade
 * for a person who must be able to open their therapy on a borrowed phone — but only while each of
 * those writes is bounded. Without a ceiling, a link is also a way to mint a million merge codes, to
 * guess somebody else's, to fill a table with four-kilobyte reports, or to erase a year of mood in a
 * loop. A review reproduced all four at roughly seven hundred calls a second.
 *
 * Deliberately in memory and deliberately coarse: this is a brake, not an audit trail, and a restart
 * clearing it costs nothing. What matters is that the cost of a million tries is a million hours.
 */
@Component
public class PortalThrottle {
    /** What one link may do per hour, by kind of action. */
    // ten pairs is all `Map.of` takes: the next kind makes this `Map.ofEntries`
    private static final Map<String, Integer> LIMITS = Map.of(
            "merge", 5,        // guessing someone else's pairing code
            "code", 10,        // minting your own
            "feedback", 5,
            "erase", 40,       // deleting what you wrote: a year of mood is not an hour's work
            "read", 60,        // a free-hours list is a live picture of someone's week
            "write", 120,      // everything else a portal can change
            "quote", 30,       // keeping or waving away a line: each tap is a row in a log that is never trimmed
            // the screen itself, which reloads after every write and on every returning tab: a
            // ceiling here is against a script, not against a person using their own portal
            "portal", 400,
            // the companion app inside the portal. One page of it is a document, a stylesheet, a script,
            // fonts and its own calls, so a person opening their programme a few times an hour spends
            // hundreds of these — the ceiling is loose by necessity, and its writes are counted apart.
            "app", 1500,
            "app_write", 300);
    /**
     * The same ceilings against an address rather than a card, and deliberately looser.
     *
     * An address is not a person: a family, a clinic's waiting room and an entire mobile network sit
     * behind one. Holding them to five pairings an hour between them is a denial of service for
     * everyone sharing that exit, while a brute-forcer needs millions of tries to be worth anything —
     * so the address ceiling only has to make the attempt expensive, not scarce.
     */
    private static final Map<String, Integer> FROM_LIMITS = Map.of(
            "merge", 60,
            "code", 60);
    private static final Duration WINDOW = Duration.ofHours(1);
    private static final int MAX_KEYS = 20_000;

    private record Bucket(Instant since, int count) {}

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    /** Counts one attempt and refuses when the hour's allowance is gone. */
    public void check(String kind, Long clientId) {
        check(kind, String.valueOf(clientId));
    }

    /**
     * The same ceiling against a second key — the caller's address — because a client id is free:
     * anyone who can register a practice can mint cards, and a per-card ceiling then holds nobody
     * back. Both have to be under the limit, so rotating one does not help.
     */
    public void check(String kind, Long clientId, String from) {
        check(kind, String.valueOf(clientId));
        if (from != null && !from.isBlank()) {
            check(kind, "@" + from, FROM_LIMITS.getOrDefault(kind, LIMITS.getOrDefault(kind, 120)));
        }
    }

    /** Lets go of everything it is holding. For tests, which are many callers behind one address. */
    public void reset() {
        buckets.clear();
    }

    private void check(String kind, String who) {
        check(kind, who, LIMITS.getOrDefault(kind, LIMITS.get("write")));
    }

    private void check(String kind, String who, int limit) {
        String key = kind + ":" + who;
        var now = Instant.now();
        // a cheap guard against unbounded growth: the map is a brake, and a brake may forget
        if (buckets.size() > MAX_KEYS) {
            buckets.entrySet().removeIf(e -> e.getValue().since().isBefore(now.minus(WINDOW)));
            // and if an hour's worth of distinct keys is still over the ceiling, forget all of it
            // rather than grow without bound: a brake that runs the machine out of memory is worse
            // than one that lets an hour through
            if (buckets.size() > MAX_KEYS) buckets.clear();
        }
        var b = buckets.compute(key, (k, cur) ->
                cur == null || cur.since().isBefore(now.minus(WINDOW))
                        ? new Bucket(now, 1)
                        : new Bucket(cur.since(), cur.count() + 1));
        if (b.count() > limit) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too many attempts, try again later");
        }
    }
}
