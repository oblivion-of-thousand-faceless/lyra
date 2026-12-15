package app.lyra.kabinet.audit;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/** The access log as the therapist sees it: "who looked at the record and when" — a legal requirement. */
@RestController
@RequestMapping("/api")
@Transactional(readOnly = true)
public class AuditController {
    public record AuditOut(Long id, String action, String ip, Instant at) {}

    private final AccessLogRepository repo;
    private final ClientService clients;
    private final CurrentTherapist current;

    public AuditController(AccessLogRepository repo, ClientService clients, CurrentTherapist current) {
        this.repo = repo;
        this.clients = clients;
        this.current = current;
    }

    @GetMapping("/clients/{clientId}/audit")
    List<AuditOut> list(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return repo.findTop200ByClientIdOrderByAtDesc(clientId).stream()
                .map(a -> new AuditOut(a.getId(), a.getAction(), a.getIp(), a.getAt())).toList();
    }
}
