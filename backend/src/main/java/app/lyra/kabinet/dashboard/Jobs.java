package app.lyra.kabinet.dashboard;

import app.lyra.kabinet.appointment.Appointment;
import app.lyra.kabinet.appointment.AppointmentRepository;
import app.lyra.kabinet.client.Client;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.config.AppProperties;
import app.lyra.kabinet.mail.MailService;
import app.lyra.kabinet.settings.SettingsService;
import app.lyra.kabinet.therapist.Therapist;
import app.lyra.kabinet.therapist.TherapistRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * Background jobs: reminding clients about an appointment (N hours ahead, from the settings)
 * and the retention policy (finished clients older than N months → archived, not
 * deleted: deletion is a deliberate act by the therapist).
 */
/**
 * Spring's default scheduler has exactly one thread, and these jobs are not all short.
 *
 * `appProgress` may hold it for five minutes, which is long enough to push the reminder sweep past
 * its ten-minute period and the 06:05 cron to 06:10. Three threads, named, so a stack trace says
 * which job is stuck.
 */
@org.springframework.context.annotation.Configuration
class SchedulerPool implements org.springframework.scheduling.annotation.SchedulingConfigurer {
    @Override public void configureTasks(org.springframework.scheduling.config.ScheduledTaskRegistrar registrar) {
        var pool = new org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler();
        pool.setPoolSize(3);
        pool.setThreadNamePrefix("jobs-");
        pool.setRemoveOnCancelPolicy(true);
        pool.initialize();
        registrar.setTaskScheduler(pool);
    }
}

@Component
public class Jobs {
    private static final Logger log = LoggerFactory.getLogger(Jobs.class);

    private final AppointmentRepository appointments;
    private final ClientRepository clients;
    private final TherapistRepository therapists;
    private final SettingsService settings;
    private final MailService mail;
    private final AppProperties props;
    private final app.lyra.kabinet.method.MethodRunRepository methodRuns;
    private final app.lyra.kabinet.method.MethodService methods;
    private final app.lyra.kabinet.person.MergeCodeRepository mergeCodes;
    private final app.lyra.kabinet.app.ClientAppRepository clientApps;
    private final app.lyra.kabinet.app.AppsService apps;

    public Jobs(AppointmentRepository appointments, ClientRepository clients, TherapistRepository therapists,
                SettingsService settings, MailService mail, AppProperties props,
                app.lyra.kabinet.method.MethodRunRepository methodRuns, app.lyra.kabinet.method.MethodService methods,
                app.lyra.kabinet.person.MergeCodeRepository mergeCodes,
                app.lyra.kabinet.app.ClientAppRepository clientApps, app.lyra.kabinet.app.AppsService apps) {
        this.clientApps = clientApps;
        this.apps = apps;
        this.appointments = appointments;
        this.clients = clients;
        this.therapists = therapists;
        this.settings = settings;
        this.mail = mail;
        this.props = props;
        this.methodRuns = methodRuns;
        this.methods = methods;
        this.mergeCodes = mergeCodes;
    }

    /**
     * The companion app's status, kept fresh by us rather than by whoever happens to open a screen.
     *
     * Nothing used to refresh it except a therapist opening a client's card, and the client's portal
     * deliberately never goes out over the network — so the day screen showed the last number the
     * *therapist* had caused to be fetched. A therapist who had not opened the card for nine days left
     * their client looking at «День 3 з 21» on the twelfth day of their own programme. A number on the
     * screen of somebody's day that is a stale copy of somebody else's last glance is worse than no
     * number.
     *
     * Deliberately outside a transaction and deliberately not on any request path: one connection at a
     * time, each with its own six-second ceiling, and a client's portal never waits for it.
     *
     * Bounded twice, because each call can take six seconds and an app that is down takes all six:
     * the longest-unchecked connections first, at most a few hundred of them, and never for longer
     * than a quarter of the period. Whatever is not reached is at the front of the queue next time.
     */
    @Scheduled(fixedDelayString = "PT20M", initialDelayString = "PT2M")
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public void appProgress() {
        if (!props.jobsEnabled()) return;
        var deadline = Instant.now().plus(Duration.ofMinutes(5));
        for (var link : clientApps.oldestChecked(300)) {
            if (Instant.now().isAfter(deadline)) {
                log.info("app status refresh ran out of its window; the rest are first next time");
                break;
            }
            var a = apps.app(link.getAppCode()).orElse(null);
            if (a == null || !a.ready()) continue;
            try {
                apps.refresh(a, link, true);
            } catch (Exception e) {
                log.warn("app {} status not refreshed for client {}: {}", link.getAppCode(), link.getClientId(), e.toString());
            }
        }
        // after the refresh whether or not it finished, and inside what is left of the same window plus a minute
        try { apps.reconcileKept(deadline.plus(Duration.ofMinutes(1))); } catch (Exception e) { log.warn("kept spaces not reconciled: {}", e.toString()); }
    }

    /** Method steps turn into homework every morning, even if neither the therapist nor the client opened LYRA today. */
    @Scheduled(cron = "0 5 6 * * *")
    @Transactional
    public void methodSteps() {
        if (!props.jobsEnabled()) return;
        for (var r : methodRuns.findAllByStatus("active")) {
            Therapist t = therapists.findById(r.getTherapistId()).orElse(null);
            if (t == null) continue;
            ZoneId zone = ZoneId.of(String.valueOf(settings.read(t).getOrDefault("timezone", "Europe/Kyiv")));
            methods.materialize(r, java.time.LocalDate.now(zone), t.getLang());
        }
    }

    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT1M")
    @Transactional
    public void reminders() {
        if (!props.jobsEnabled()) return;
        sendReminders(Instant.now());
    }

    /** The ceiling `SettingsService` allows for `reminder_hours`, so the scan window matches the setting. */
    private static final int MAX_REMINDER_HOURS = 168;

    /** Kept separate from the scheduler so that tests can call it directly with a fixed "now". */
    public int sendReminders(Instant now) {
        int sent = 0;
        // As far ahead as the longest lead time a therapist may set. The window was a fixed 72 hours
        // while the setting allows a week, so «за тиждень» quietly became «за три дні» with nothing said.
        for (Appointment a : appointments.dueForReminder(now, now.plus(Duration.ofHours(MAX_REMINDER_HOURS)))) {
            Therapist t = therapists.findById(a.getTherapistId()).orElse(null);
            Client c = clients.findById(a.getClientId()).orElse(null);
            if (t == null || c == null) continue;
            Map<String, Object> s = settings.read(t);
            int hours = settings.intOf(s, "reminder_hours");
            if (a.getStartsAt().isAfter(now.plus(Duration.ofHours(hours)))) continue;
            // A client with no address is not a client who has been reminded. Stamping first and
            // checking afterwards meant `dueForReminder` never offered this meeting again, so filling
            // the email in later sent nothing — ever.
            if (c.getEmail().isBlank()) continue;
            a.setReminderSentAt(now);
            appointments.save(a);
            ZoneId zone = ZoneId.of(String.valueOf(s.getOrDefault("timezone", "Europe/Kyiv")));
            String when = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").format(a.getStartsAt().atZone(zone));
            String who = String.valueOf(s.getOrDefault("portal_display_name", "")).isBlank() ? t.getName() : String.valueOf(s.get("portal_display_name"));
            boolean uk = !"en".equals(t.getLang());
            mail.enqueue(t.getId(), c.getEmail(),
                    uk ? "Нагадування про зустріч " + when : "Appointment reminder " + when,
                    uk ? "Нагадуємо про зустріч " + when + (who.isBlank() ? "" : " з " + who) + "." + (a.getLocation().isBlank() ? "" : "\nДе: " + a.getLocation())
                       : "Reminder: appointment on " + when + (who.isBlank() ? "" : " with " + who) + "." + (a.getLocation().isBlank() ? "" : "\nWhere: " + a.getLocation()),
                    "appointment_reminder");
            sent++;
        }
        return sent;
    }

    /**
     * Expired pairing codes. This used to run on a request path — any portal minting a code deleted
     * every therapist's expired rows — which is a table scan a client can trigger ten times an hour.
     * It is housekeeping, so it keeps housekeeping hours.
     */
    @Scheduled(cron = "0 15 3 * * *")
    @Transactional
    public void purgeMergeCodes() {
        if (!props.jobsEnabled()) return;
        mergeCodes.purgeExpired(Instant.now());
    }

    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    public void retention() {
        if (!props.jobsEnabled()) return;
        int n = applyRetention(LocalDate.now());
        if (n > 0) log.info("retention: archived {} finished clients", n);
    }

    public int applyRetention(LocalDate today) {
        int archived = 0;
        for (Therapist t : therapists.findAll()) {
            int months = settings.intOf(settings.read(t), "retention_months");
            for (Client c : clients.findAllByTherapistIdAndArchivedAtIsNull(t.getId())) {
                if (!"finished".equals(c.getStatus())) continue;
                LocalDate updated = LocalDate.ofInstant(c.getUpdatedAt(), ZoneOffset.UTC);
                if (updated.plusMonths(months).isBefore(today)) {
                    c.setArchivedAt(Instant.now());
                    clients.save(c);
                    archived++;
                }
            }
        }
        return archived;
    }
}
