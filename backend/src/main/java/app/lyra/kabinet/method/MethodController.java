package app.lyra.kabinet.method;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.method.MethodService.MethodOut;
import app.lyra.kabinet.method.MethodService.RunOut;
import app.lyra.kabinet.settings.SettingsService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/** The catalogue of methods, access to them, and assigning them to clients. */
@RestController
@RequestMapping("/api")
@Transactional
public class MethodController {
    public record StartIn(@NotNull Long methodId, LocalDate startedOn) {}

    private final MethodRepository methods;
    private final MethodRunRepository runs;
    private final MethodService service;
    private final ClientService clients;
    private final SettingsService settings;
    private final CurrentTherapist current;

    public MethodController(MethodRepository methods, MethodRunRepository runs, MethodService service, ClientService clients,
                            SettingsService settings, CurrentTherapist current) {
        this.methods = methods; this.runs = runs; this.service = service; this.clients = clients; this.settings = settings; this.current = current;
    }

    private LocalDate today() {
        return settings.today(current.get());
    }

    @GetMapping("/methods")
    List<MethodOut> catalogue() {
        return service.catalogue(current.id(), current.get().getLang());
    }

    @GetMapping("/methods/{id}")
    MethodOut one(@PathVariable Long id) {
        return service.out(service.visible(current.id(), id), current.id(), current.get().getLang());
    }

    /** A therapist's own method: they are the author and may change anything. */
    @PostMapping("/methods")
    @ResponseStatus(HttpStatus.CREATED)
    MethodOut create(@RequestBody Map<String, Object> body) {
        var lang = current.get().getLang();
        var m = new Method();
        m.setTherapistId(current.id());
        m.setCode("own-" + current.id() + "-" + System.currentTimeMillis() % 1000000);
        m.setKind("marathon");
        m.setDays(MethodService.intOf(body.getOrDefault("days", 21), "days"));
        m.setTitleUk(""); m.setTitleEn("");
        if (!body.containsKey("title")) throw ApiException.unprocessable("title is required");
        return service.out(service.save(m, body, lang), current.id(), lang);
    }

    @PatchMapping("/methods/{id}")
    MethodOut patch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var lang = current.get().getLang();
        return service.out(service.save(service.owned(current.id(), id), body, lang), current.id(), lang);
    }

    @DeleteMapping("/methods/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id) {
        var m = service.owned(current.id(), id);
        // the assignments stay: clients already have homework from this method, and we do not rewrite history
        if (runs.countByMethodIdAndTherapistId(m.getId(), current.id()) > 0) throw new ApiException(HttpStatus.CONFLICT, "method is in use");
        methods.delete(m);
    }

    /** "Make my own copy": a catalogue method can be rewritten to suit you, and the original stays as it is. */
    @PostMapping("/methods/{id}/copy")
    @ResponseStatus(HttpStatus.CREATED)
    MethodOut copy(@PathVariable Long id) {
        var lang = current.get().getLang();
        var m = service.visible(current.id(), id);
        // `start` has refused an app's method since the marathon existed twice; `copy` did not, and a
        // copy comes back with an empty `app_code` — so two clicks turned a method the app delivers
        // into one of ours, and `start` then accepted it. The same rule, on the other door.
        if (!m.getAppCode().isBlank()) throw ApiException.unprocessable("method: delivered by an app");
        return service.out(service.copy(current.id(), m, lang), current.id(), lang);
    }

    /** Requesting access to a paid method: a free one is already open, a paid one waits for a decision. */
    @PostMapping("/methods/{id}/request")
    MethodOut request(@PathVariable Long id) {
        var m = service.visible(current.id(), id);
        if (m.getPriceCents() > 0) service.request(current.id(), m);
        return service.out(m, current.id(), current.get().getLang());
    }

    @GetMapping("/clients/{clientId}/methods")
    List<RunOut> forClient(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        var lang = current.get().getLang();
        service.materializeAll(clientId, today(), lang);
        return service.forClient(clientId, today(), lang);
    }

    @PostMapping("/clients/{clientId}/methods")
    @ResponseStatus(HttpStatus.CREATED)
    RunOut start(@PathVariable Long clientId, @Valid @RequestBody StartIn in) {
        clients.getOwned(current.id(), clientId);
        var m = service.visible(current.id(), in.methodId());
        // a method a companion app delivers is handed over by connecting the client to that app,
        // not by copying its days into LYRA — that is what made the marathon exist twice
        if (!m.getAppCode().isBlank()) throw ApiException.unprocessable("method_id: delivered by an app");
        var lang = current.get().getLang();
        var r = service.start(current.id(), clientId, m, in.startedOn() == null ? today() : in.startedOn(), today(), lang);
        return service.out(r, today(), lang);
    }

    @PatchMapping("/method-runs/{id}")
    RunOut patchRun(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var r = runs.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("run"));
        Object status = body.get("status");
        if (status != null) {
            String s = String.valueOf(status);
            if (!s.matches("active|paused|done")) throw ApiException.unprocessable("status: invalid value");
            r.setStatus(s);
            if (s.equals("done") && r.getFinishedOn() == null) r.setFinishedOn(today());
            if (!s.equals("done")) r.setFinishedOn(null);
        }
        runs.save(r);
        return service.out(r, today(), current.get().getLang());
    }

    @DeleteMapping("/method-runs/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteRun(@PathVariable Long id) {
        var r = runs.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("run"));
        service.remove(r);
    }
}
