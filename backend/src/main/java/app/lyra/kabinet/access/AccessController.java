package app.lyra.kabinet.access;

import app.lyra.kabinet.access.AccessDtos.*;
import app.lyra.kabinet.audit.AuditService;
import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.config.AppProperties;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api")
@Transactional
public class AccessController {
    private final ClientAccessRepository repo;
    private final AccessService service;
    private final ClientService clients;
    private final CurrentTherapist current;
    private final AppProperties props;
    private final AuditService audit;

    public AccessController(ClientAccessRepository repo, AccessService service, ClientService clients,
                            CurrentTherapist current, AppProperties props, AuditService audit) {
        this.repo = repo;
        this.service = service;
        this.clients = clients;
        this.current = current;
        this.props = props;
        this.audit = audit;
    }

    private String baseUrl(HttpServletRequest req) {
        if (props.publicBaseUrl() != null && !props.publicBaseUrl().isBlank()) {
            return props.publicBaseUrl().replaceAll("/+$", "");
        }
        // with no explicit setting we take the request's host: localhost:8810 locally, the machine name over Tailscale
        return ServletUriComponentsBuilder.fromRequestUri(req).replacePath(null).build().toUriString();
    }

    @GetMapping("/clients/{clientId}/access")
    List<AccessOut> list(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return repo.findAllByClientIdOrderByCreatedAtDescIdDesc(clientId).stream().map(AccessOut::of).toList();
    }

    /**
     * A new link retires the old ones — unless the caller says otherwise.
     *
     * The link *is* the whole credential, and this button had no cap and no retirement: one demo client
     * had eighty-five live links, so every forwarded email, shared laptop and screenshot of the last three
     * months still opened that person's portal, and closing them meant eighty-four separate clicks. A
     * therapist re-sending a link means "use this one now", which is what happens by default; `keep_old`
     * is there for the case where two devices genuinely need their own.
     */
    @PostMapping("/clients/{clientId}/access")
    @ResponseStatus(HttpStatus.CREATED)
    AccessCreated create(@PathVariable Long clientId, @Valid @RequestBody(required = false) AccessIn in, HttpServletRequest req) {
        clients.getOwned(current.id(), clientId);
        boolean keepOld = in != null && Boolean.TRUE.equals(in.keepOld());
        int retired = 0;
        if (!keepOld) {
            var now = Instant.now();
            for (var old : repo.findAllByClientIdAndRevokedAtIsNull(clientId)) {
                old.setRevokedAt(now);
                repo.save(old);
                retired += 1;
            }
            if (retired > 0) audit.log(current.id(), clientId, "revoke_link", req);
        }
        var issued = service.issue(current.id(), clientId, in == null ? null : in.ttlDays());
        audit.log(current.id(), clientId, "issue_link", req);
        return new AccessCreated(AccessOut.of(issued.access()), baseUrl(req) + "/c/" + issued.token(), retired);
    }

    @PostMapping("/access/{id}/revoke")
    AccessOut revoke(@PathVariable Long id, HttpServletRequest req) {
        var a = repo.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("access"));
        if (a.getRevokedAt() == null) a.setRevokedAt(Instant.now());
        // Written down. Issuing was logged and cutting off was not, so the access log — the screen whose
        // own javadoc calls it a legal requirement — could say when somebody was given a way in and never
        // when it was taken away.
        audit.log(current.id(), a.getClientId(), "revoke_link", req);
        return AccessOut.of(repo.save(a));
    }
}
