package app.lyra.kabinet.app;

import app.lyra.kabinet.app.AppsService.AppOut;
import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * A client's apps: the catalogue, connecting them, revoking access.
 *
 * No transaction is opened here. Every path in this file reaches the companion app over HTTP with a
 * six-second timeout, and a transaction around that is a pooled database connection held for those
 * six seconds — ten client cards opened while Atlas is down emptied the pool. The service marks its
 * own boundaries, and each write is its own short transaction on the far side of the network call.
 */
@RestController
@RequestMapping("/api")
public class AppsController {
    public record ConnectIn(@NotBlank String appCode, Map<String, Object> capabilities, Map<String, Object> setup) {}

    private final AppsService service;
    private final ClientAppRepository repo;
    private final ClientService clients;
    private final CurrentTherapist current;
    private final app.lyra.kabinet.method.MethodService methods;

    private final TherapistSpaceRepository own;

    public AppsController(AppsService service, ClientAppRepository repo, ClientService clients, CurrentTherapist current,
                          app.lyra.kabinet.method.MethodService methods, TherapistSpaceRepository own) {
        this.service = service; this.repo = repo; this.clients = clients; this.current = current; this.methods = methods; this.own = own;
    }

    @GetMapping("/clients/{clientId}/apps")
    List<AppOut> forClient(@PathVariable Long clientId, @RequestParam(defaultValue = "false") boolean refresh) {
        clients.getOwned(current.id(), clientId);
        return service.forClient(clientId, true, refresh);
    }

    @PostMapping("/clients/{clientId}/apps")
    @ResponseStatus(HttpStatus.CREATED)
    List<AppOut> connect(@PathVariable Long clientId, @Valid @RequestBody ConnectIn in) {
        var c = clients.getOwned(current.id(), clientId);
        // a paid method an app delivers is paid for by licensing the method; that licence is what
        // opens the app, or the price on the catalogue card buys nothing at all
        if (!methods.mayConnect(current.id(), in.appCode())) {
            throw new app.lyra.kabinet.common.ApiException(HttpStatus.PAYMENT_REQUIRED, "method licence required");
        }
        service.connect(current.id(), clientId, in.appCode(), c.getName(), in.capabilities(), in.setup());
        return service.forClient(clientId, false);
    }

    /** The areas a goal can go into, for the therapist's own picker. */
    @GetMapping("/client-apps/{id}/areas")
    List<java.util.Map<String, Object>> areas(@PathVariable Long id) {
        return service.areas(repo.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("app")));
    }

    public record GoalIn(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 200) String title,
                         @jakarta.validation.constraints.Size(max = 40) String area,
                         Integer priority) {}

    /** A goal the therapist sets inside the client's app, marked in the app as theirs. */
    @PostMapping("/client-apps/{id}/goals")
    @ResponseStatus(HttpStatus.CREATED)
    java.util.Map<String, Object> addGoal(@PathVariable Long id, @Valid @RequestBody GoalIn in) {
        var link = repo.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("app"));
        return service.addGoal(link, in.title().strip(), in.area(), in.priority() == null ? 2 : in.priority());
    }

    /** What the client may do inside an app they already have. */
    @PatchMapping("/client-apps/{id}/capabilities")
    List<AppOut> capabilities(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var link = repo.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("link"));
        service.setCapabilities(link, body);
        return service.forClient(link.getClientId(), false);
    }

    /** Bring back what the client had in an area before it was switched off and on again. */
    @PostMapping("/client-apps/{id}/capabilities/{name}/restore")
    List<AppOut> restore(@PathVariable Long id, @PathVariable String name) {
        var link = repo.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("link"));
        service.restoreCapability(link, name);
        return service.forClient(link.getClientId(), false);
    }

    @DeleteMapping("/client-apps/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable Long id) {
        var link = repo.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("link"));
        service.revoke(link);
    }

    /**
     * The therapist's own door into the app. It exists once a paid method the app delivers has been
     * licensed — Atlas is what the licence buys — and it is made on the first ask, then handed back
     * unchanged: the same space, the same link, for good.
     */
    @GetMapping("/apps/{code}/mine")
    java.util.Map<String, Object> mine(@PathVariable String code) {
        var a = service.required(code);
        boolean allowed = a.ready() && methods.mayConnect(current.id(), code);
        var have = own.findByTherapistIdAndAppCode(current.id(), code).orElse(null);
        return java.util.Map.of("allowed", allowed, "url", have == null ? "" : have.getUrl());
    }

    @PostMapping("/apps/{code}/mine")
    java.util.Map<String, Object> openMine(@PathVariable String code) {
        var a = service.required(code);
        if (!a.ready()) throw new app.lyra.kabinet.common.ApiException(HttpStatus.SERVICE_UNAVAILABLE, "app is not configured");
        if (!methods.mayConnect(current.id(), code)) {
            throw new app.lyra.kabinet.common.ApiException(HttpStatus.PAYMENT_REQUIRED, "method licence required");
        }
        var have = own.findByTherapistIdAndAppCode(current.id(), code).orElse(null);
        if (have == null) {
            var made = service.ownSpace(a, current.id(), current.get().getName() == null ? "" : current.get().getName());
            have = new TherapistSpace();
            have.setTherapistId(current.id()); have.setAppCode(code);
            have.setSpace(made.get("space")); have.setUrl(made.get("url"));
            have = own.save(have);
        }
        return java.util.Map.of("allowed", true, "url", have.getUrl());
    }
}
