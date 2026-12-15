package app.lyra.kabinet.audit;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who looked at a record and when.
 *
 * <p>Each row is its own transaction. Riding the caller's meant a rollback took the log with it — and the
 * worst case is the one that matters most: the whole-account export writes one row per client inside a
 * single transaction, so a failure on the hundred-and-eightieth client left the log saying nobody had
 * looked while a hundred and seventy-nine people's records had been read. `MergeAttempts` solved exactly
 * this with `REQUIRES_NEW`; the log that `AuditController` calls a legal requirement did not have it.
 *
 * <p>A failure to write the row is logged and swallowed: an audit trail that can refuse an export is a
 * worse product than one with a gap in it, and the gap is visible.
 */
@Service
public class AuditService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AuditService.class);

    private final AccessLogRepository repo;

    public AuditService(AccessLogRepository repo) {
        this.repo = repo;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(Long therapistId, Long clientId, String action, HttpServletRequest req) {
        try {
            repo.save(new AccessLog(therapistId, clientId, action, req == null ? "" : req.getRemoteAddr()));
        } catch (RuntimeException e) {
            log.error("access log not written: {} {} {}", therapistId, clientId, action, e);
        }
    }
}
