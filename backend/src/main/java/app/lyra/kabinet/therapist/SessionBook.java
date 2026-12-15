package app.lyra.kabinet.therapist;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which sessions belong to which therapist, so a new password can end the old ones.
 *
 * Changing a password — or resetting it after losing it — is the one action a person takes precisely to
 * stop somebody else being signed in as them. It set a new hash and nothing else: every session already
 * open stayed open, on every device, indefinitely. Sessions live in this process (that is stated in
 * CLAUDE.md and is why a restart signs everybody out), so the book that tracks them lives here too.
 *
 * Deliberately not a per-request database read: the alternative was stamping a "credentials changed"
 * time on the therapist and comparing it on every call, which buys the same property for the price of a
 * query on the hottest path in the product.
 */
@Component
public class SessionBook implements HttpSessionListener {
    private static final Logger log = LoggerFactory.getLogger(SessionBook.class);

    private final Map<Long, Set<HttpSession>> byTherapist = new ConcurrentHashMap<>();

    /** Called when a session is established for somebody. */
    public void opened(Long therapistId, HttpSession session) {
        byTherapist.compute(therapistId, (k, v) -> {
            var into = v == null ? ConcurrentHashMap.<HttpSession>newKeySet() : v;
            into.add(session);
            return into;
        });
    }

    /**
     * Ends every session of this therapist except the one asking. Returns how many it ended.
     *
     * The caller keeps their own session on purpose: a person changing their password from their own
     * browser is not asking to be signed out of it.
     */
    public int endOthers(Long therapistId, String keepId) {
        var sessions = byTherapist.get(therapistId);
        if (sessions == null) return 0;
        int ended = 0;
        for (var s : sessions) {
            try {
                if (s.getId().equals(keepId)) continue;
                s.invalidate();
                ended += 1;
            } catch (IllegalStateException already) {
                sessions.remove(s);   // it had ended on its own
            }
        }
        return ended;
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent event) {
        var gone = event.getSession();
        byTherapist.forEach((id, set) -> {
            if (set.remove(gone) && set.isEmpty()) byTherapist.remove(id, set);
        });
        log.debug("session ended, {} therapists still have one", byTherapist.size());
    }
}
