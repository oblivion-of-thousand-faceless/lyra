package app.lyra.kabinet.journal;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.therapist.CurrentTherapist;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** The journal from the therapist's side: read-only, and non-private entries only. */
@RestController
@RequestMapping("/api")
@Transactional(readOnly = true)
public class JournalController {
    public record EntryOut(Long id, Long clientId, String kind, String text, Integer mood, List<String> tags,
                           Map<String, Object> fields, boolean privateEntry, Instant at) {}

    private final JournalRepository repo;
    private final ClientService clients;
    private final CurrentTherapist current;
    private final Json json;

    public JournalController(JournalRepository repo, ClientService clients, CurrentTherapist current, Json json) {
        this.repo = repo;
        this.clients = clients;
        this.current = current;
        this.json = json;
    }

    public EntryOut out(JournalEntry e) {
        return new EntryOut(e.getId(), e.getClientId(), e.getKind(), e.getText(), e.getMood(),
                json.read(e.getTags(), Json.STRINGS, List.of()), json.read(e.getFields(), Json.MAP, null), e.isPrivateEntry(), e.getAt());
    }

    @GetMapping("/clients/{clientId}/journal")
    List<EntryOut> list(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return repo.findAllByClientIdAndPrivateEntryFalseOrderByAtDesc(clientId).stream().map(this::out).toList();
    }
}
