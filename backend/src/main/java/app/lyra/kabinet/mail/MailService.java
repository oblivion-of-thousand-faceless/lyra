package app.lyra.kabinet.mail;

import app.lyra.kabinet.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Properties;

/**
 * Mail through a queue in the database: a message first lands in email_outbox (transactionally
 * with the action that caused it), and a background job sends it. Without an SMTP host
 * messages are marked logged and written to the log — that way the product works locally
 * and in the demo, while in production it is enough to set KABINET_MAIL_HOST.
 */
@Service
public class MailService {
    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final EmailOutboxRepository outbox;
    private final AppProperties props;
    private final JavaMailSender sender;

    public MailService(EmailOutboxRepository outbox, AppProperties props) {
        this.outbox = outbox;
        this.props = props;
        this.sender = props.mail().smtp() ? buildSender(props.mail()) : null;
    }

    private static JavaMailSender buildSender(AppProperties.Mail m) {
        var s = new JavaMailSenderImpl();
        s.setHost(m.host());
        s.setPort(m.port());
        s.setUsername(m.username());
        s.setPassword(m.password());
        Properties p = s.getJavaMailProperties();
        p.put("mail.smtp.auth", "true");
        p.put("mail.smtp.starttls.enable", "true");
        return s;
    }

    @Transactional
    public EmailOutbox enqueue(Long therapistId, String to, String subject, String body, String kind) {
        var e = new EmailOutbox();
        e.setTherapistId(therapistId);
        e.setToEmail(to);
        e.setSubject(subject);
        e.setBody(body);
        e.setKind(kind);
        if (sender == null) {
            e.setStatus("logged");
            e.setSentAt(Instant.now());
            log.info("[mail:{}] to={} subject={}\n{}", kind, to, subject, body);
        }
        return outbox.save(e);
    }

    /** Six goes, the wait doubling from two minutes: 2 + 4 + 8 + 16 + 32 — about an hour of a host being down. */
    private static final int MAX_ATTEMPTS = 6;
    private static final long FIRST_WAIT_SECONDS = 120;

    /**
     * Deliberately not `@Transactional`.
     *
     * Fifty SMTP sends inside one transaction held a pooled connection for the length of all of them,
     * and — worse — committed their statuses only at the very end: a crash in the middle re-sent every
     * message already delivered, so clients got the same reminder twice. Each row is now its own short
     * transaction, opened by the repository on the far side of its own send.
     */
    @Scheduled(fixedDelayString = "PT30S", initialDelayString = "PT20S")
    public void flush() {
        if (sender == null || !props.jobsEnabled()) return;
        for (EmailOutbox e : outbox.findTop50ByStatusAndNextTryAtLessThanEqualOrderByCreatedAtAsc("queued", Instant.now())) {
            try {
                var msg = new SimpleMailMessage();
                msg.setFrom(props.mail().from());
                msg.setTo(e.getToEmail());
                msg.setSubject(e.getSubject());
                msg.setText(e.getBody());
                sender.send(msg);
                e.setStatus("sent");
                e.setSentAt(Instant.now());
                e.setError("");
            } catch (Exception ex) {
                // a mail host refusing for a minute must not cost somebody their password reset
                e.setAttempts(e.getAttempts() + 1);
                e.setError(ex.toString());
                if (e.getAttempts() >= MAX_ATTEMPTS) {
                    e.setStatus("failed");
                    log.error("mail to {} given up after {} attempts: {}", e.getToEmail(), e.getAttempts(), ex.toString());
                } else {
                    e.setNextTryAt(Instant.now().plusSeconds(FIRST_WAIT_SECONDS << (e.getAttempts() - 1)));
                    log.warn("mail to {} failed (attempt {}), retrying: {}", e.getToEmail(), e.getAttempts(), ex.toString());
                }
            }
            // inside the loop's own guard: a row that cannot be saved must not take the rest of the batch
            // down with it — those letters are then simply retried on the next tick
            try {
                outbox.save(e);
            } catch (Exception ex) {
                log.warn("mail row {} could not be updated: {}", e.getId(), ex.toString());
            }
        }
    }
}
