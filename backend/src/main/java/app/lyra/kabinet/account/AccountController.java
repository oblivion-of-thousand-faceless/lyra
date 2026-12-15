package app.lyra.kabinet.account;

import app.lyra.kabinet.appointment.AppointmentRepository;
import app.lyra.kabinet.audit.AccessLogRepository;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.export.ExportController;
import app.lyra.kabinet.therapist.AuthDtos;
import app.lyra.kabinet.therapist.CurrentTherapist;
import app.lyra.kabinet.therapist.TherapistRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

/** The account as a whole: exporting everything (a GDPR copy) and deleting it with password confirmation. */
@RestController
@RequestMapping("/api/account")
@Transactional
public class AccountController {
    public record DeleteIn(@NotBlank String password) {}

    private final CurrentTherapist current;
    private final TherapistRepository therapists;
    private final ClientRepository clients;
    private final ExportController export;
    private final AccessLogRepository audit;
    private final AppointmentRepository appointments;
    private final PasswordEncoder encoder;
    private final app.lyra.kabinet.document.DocumentRepository documents;
    private final app.lyra.kabinet.feed.RegionEventRepository regionEvents;
    private final app.lyra.kabinet.feed.NewsItemRepository newsItems;
    private final app.lyra.kabinet.document.StorageService storage;

    public AccountController(CurrentTherapist current, TherapistRepository therapists, ClientRepository clients,
                             ExportController export, AccessLogRepository audit, AppointmentRepository appointments,
                             PasswordEncoder encoder, app.lyra.kabinet.document.DocumentRepository documents,
                             app.lyra.kabinet.feed.RegionEventRepository regionEvents,
                             app.lyra.kabinet.feed.NewsItemRepository newsItems,
                             app.lyra.kabinet.document.StorageService storage) {
        this.documents = documents;
        this.storage = storage;
        this.current = current;
        this.therapists = therapists;
        this.clients = clients;
        this.export = export;
        this.audit = audit;
        this.appointments = appointments;
        this.encoder = encoder;
        this.regionEvents = regionEvents;
        this.newsItems = newsItems;
    }

    @GetMapping("/export")
    ResponseEntity<Map<String, Object>> exportAll(HttpServletRequest req) {
        var t = current.get();
        var body = new LinkedHashMap<String, Object>();
        body.put("therapist", AuthDtos.TherapistOut.of(t));
        body.put("settings", t.getSettings());
        body.put("clients", Stream.concat(
                clients.findAllByTherapistIdAndArchivedAtIsNull(t.getId()).stream(),
                clients.findAllByTherapistIdAndArchivedAtIsNotNull(t.getId()).stream())
                .map(c -> export.export(c.getId(), req).getBody()).toList());
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"lyra-account-" + t.getId() + ".json\"")
                .body(body);
    }

    /** Account deletion cascades to everything tied to the therapist. The password is mandatory. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@Valid @RequestBody DeleteIn in, HttpServletRequest req) {
        var t = current.get();
        if (!encoder.matches(in.password(), t.getPasswordHash())) throw new ApiException(HttpStatus.UNAUTHORIZED, "wrong password");
        // The files come off disk *after* the transaction commits: deleting them first meant a rollback
        // restored every row pointing at a file that was already gone.
        var keys = documents.findAllByTherapistId(t.getId()).stream().map(d -> d.getStorageKey()).toList();
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCommit() { keys.forEach(storage::delete); }
                    });
        } else {
            keys.forEach(storage::delete);
        }

        // Demo rows live in shared tables without a therapist_id, so the cascade will not take them —
        // but they are shared with *everyone*, and this ran unconditionally: one therapist deleting
        // their own account emptied the news and the regional events for every other practice on the
        // instance. Only the account that seeded them clears them.
        if (t.getDemoSeededAt() != null && !therapists.existsByDemoSeededAtIsNotNullAndIdNot(t.getId())) {
            regionEvents.deleteBySource("demo");
            newsItems.deleteDemo();
        }
        therapists.delete(t);
        therapists.flush();
        var session = req.getSession(false);
        if (session != null) session.invalidate();
    }
}
