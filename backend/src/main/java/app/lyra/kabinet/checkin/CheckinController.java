package app.lyra.kabinet.checkin;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.therapist.CurrentTherapist;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api")
@Transactional(readOnly = true)
public class CheckinController {
    public record CheckinOut(Long id, int mood, String note, List<String> tags, Instant at) {}

    private final CheckinRepository repo;
    private final ClientService clients;
    private final CurrentTherapist current;
    private final Json json;

    public CheckinController(CheckinRepository repo, ClientService clients, CurrentTherapist current, Json json) {
        this.repo = repo;
        this.clients = clients;
        this.current = current;
        this.json = json;
    }

    public CheckinOut out(Checkin c) {
        return new CheckinOut(c.getId(), c.getMood(), c.getNote(), json.read(c.getTags(), Json.STRINGS, List.of()), c.getAt());
    }

    @GetMapping("/clients/{clientId}/checkins")
    List<CheckinOut> list(@PathVariable Long clientId, @RequestParam(defaultValue = "90") int days) {
        clients.getOwned(current.id(), clientId);
        return repo.findAllByClientIdAndAtGreaterThanEqualOrderByAtAsc(clientId, Instant.now().minus(Duration.ofDays(days)))
                .stream().map(this::out).toList();
    }
}
