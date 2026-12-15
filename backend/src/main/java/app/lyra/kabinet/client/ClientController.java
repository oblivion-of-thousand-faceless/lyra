package app.lyra.kabinet.client;

import app.lyra.kabinet.audit.AuditService;
import app.lyra.kabinet.client.ClientDtos.ClientIn;
import app.lyra.kabinet.client.ClientDtos.ClientOut;
import app.lyra.kabinet.document.DocumentRepository;
import app.lyra.kabinet.document.StorageService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

@RestController
@RequestMapping("/api/clients")
@Transactional
public class ClientController {
    private final ClientService service;
    private final ClientRepository repo;
    private final CurrentTherapist current;
    private final AuditService audit;
    private final DocumentRepository documents;
    private final StorageService storage;

    public ClientController(ClientService service, ClientRepository repo, CurrentTherapist current, AuditService audit,
                            DocumentRepository documents, StorageService storage) {
        this.documents = documents;
        this.storage = storage;
        this.service = service;
        this.repo = repo;
        this.current = current;
        this.audit = audit;
    }

    @GetMapping
    List<ClientOut> list(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "false") boolean archived,
                         @RequestParam(defaultValue = "") String status, @RequestParam(defaultValue = "") String tag,
                         @RequestParam(defaultValue = "true") boolean summary) {
        var rows = service.list(current.id(), q, archived, status, tag);
        if (!summary) return rows.stream().map(c -> service.out(c, false)).toList();
        var sums = service.summaries(rows);
        return rows.stream().map(c -> service.out(c, sums.get(c.getId()))).toList();
    }

    /** All of the therapist's tags — for autocomplete and filtering. */
    @GetMapping("/tags")
    List<String> tags() {
        var all = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        repo.findAllByTherapistIdAndArchivedAtIsNull(current.id()).forEach(c -> all.addAll(service.tags(c)));
        return List.copyOf(all);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ClientOut create(@Valid @RequestBody ClientIn in) {
        return service.out(service.create(current.id(), in));
    }

    @GetMapping("/{id}")
    ClientOut read(@PathVariable Long id, HttpServletRequest req) {
        var c = service.getOwned(current.id(), id);
        audit.log(current.id(), id, "view_client", req);
        return service.out(c);
    }

    @PatchMapping("/{id}")
    ClientOut patch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return service.out(service.patch(service.getOwned(current.id(), id), body));
    }

    /**
     * Closing the work. Not a silence and not a lock: the client keeps everything, the portal moves its
     * focus to what stays with them, and the note and the plan for a hard day are what the therapist
     * leaves in their hands (research 9, the termination literature).
     */
    @PostMapping("/{id}/close")
    ClientOut close(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        var c = service.getOwned(current.id(), id);
        var in = body == null ? Map.<String, Object>of() : body;
        c.setStatus("finished");
        if (c.getClosedAt() == null) c.setClosedAt(Instant.now());
        c.setClosingNote(String.valueOf(in.getOrDefault("note", "")).trim());
        c.setClosingPlan(String.valueOf(in.getOrDefault("plan", "")).trim());
        return service.out(repo.save(c));
    }

    /** The door was never locked: the work resumes and the portal comes back as it was. */
    @PostMapping("/{id}/reopen")
    ClientOut reopen(@PathVariable Long id) {
        var c = service.getOwned(current.id(), id);
        c.setStatus("active");
        c.setClosedAt(null);
        return service.out(repo.save(c));
    }

    @PostMapping("/{id}/archive")
    ClientOut archive(@PathVariable Long id) {
        var c = service.getOwned(current.id(), id);
        if (c.getArchivedAt() == null) c.setArchivedAt(Instant.now());
        return service.out(repo.save(c));
    }

    @PostMapping("/{id}/unarchive")
    ClientOut unarchive(@PathVariable Long id) {
        var c = service.getOwned(current.id(), id);
        c.setArchivedAt(null);
        return service.out(repo.save(c));
    }

    /** Hard deletion — a GDPR requirement. The database cascade clears all 22 related tables; we remove the files from disk ourselves. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id, HttpServletRequest req) {
        var c = service.getOwned(current.id(), id);
        audit.log(current.id(), id, "delete_client", req);
        documents.findAllByClientId(id).forEach(d -> storage.delete(d.getStorageKey()));
        repo.delete(c);
        repo.flush();
    }
}
