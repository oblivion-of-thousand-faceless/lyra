package app.lyra.kabinet.measure;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.measure.MeasureDtos.*;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@Transactional
public class MeasureController {
    private final MeasureRepository repo;
    private final MeasureService service;
    private final ClientService clients;
    private final CurrentTherapist current;

    public MeasureController(MeasureRepository repo, MeasureService service, ClientService clients, CurrentTherapist current) {
        this.repo = repo;
        this.service = service;
        this.clients = clients;
        this.current = current;
    }

    /** The measure definitions (texts in both languages) — for the therapist's forms and for the portal. */
    @GetMapping("/instruments")
    List<Map<String, Object>> instruments() {
        return Instruments.ALL.stream().map(i -> Map.<String, Object>of(
                "code", i.code(), "title", i.title(), "intro", i.intro(), "items", i.items(),
                "options", i.options(), "max_score", i.maxScore(),
                "bands", i.bands().stream().map(b -> Map.of("from", b.from(), "to", b.to(), "key", b.key())).toList()
        )).toList();
    }

    @GetMapping("/clients/{clientId}/measures")
    List<MeasureOut> list(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return repo.findAllByClientIdOrderByRequestedAtDesc(clientId).stream().map(service::out).toList();
    }

    @PostMapping("/clients/{clientId}/measures")
    @ResponseStatus(HttpStatus.CREATED)
    MeasureOut create(@PathVariable Long clientId, @Valid @RequestBody MeasureIn in) {
        var c = clients.getOwned(current.id(), clientId);
        var m = service.request(current.id(), c, in.instrument());
        if (in.answers() != null) m = service.fill(m, in.answers(), "therapist");
        return service.out(m);
    }

    @DeleteMapping("/measures/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id) {
        repo.delete(repo.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("measure")));
    }
}
