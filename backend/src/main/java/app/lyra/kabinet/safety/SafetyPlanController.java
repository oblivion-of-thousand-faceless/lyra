package app.lyra.kabinet.safety;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.therapist.CurrentTherapist;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** The safety plan: GET returns every section (empty strings if there is no plan yet), PUT stores only the known sections. */
@RestController
@RequestMapping("/api")
@Transactional
public class SafetyPlanController {
    public record PlanOut(Long clientId, Map<String, String> sections, Instant updatedAt, boolean filled) {}

    private final SafetyPlanRepository repo;
    private final ClientService clients;
    private final CurrentTherapist current;
    private final Json json;

    public SafetyPlanController(SafetyPlanRepository repo, ClientService clients, CurrentTherapist current, Json json) {
        this.repo = repo;
        this.clients = clients;
        this.current = current;
        this.json = json;
    }

    /** The sections in a fixed order; filled tells whether at least one of them is non-empty. */
    public PlanOut out(Long clientId, SafetyPlan p) {
        var raw = p == null ? Map.<String, Object>of() : json.read(p.getSections(), Json.MAP, Map.of());
        var sections = new LinkedHashMap<String, String>();
        for (String s : SafetyPlan.SECTIONS) sections.put(s, String.valueOf(raw.getOrDefault(s, "")));
        boolean filled = sections.values().stream().anyMatch(v -> !v.isBlank());
        return new PlanOut(clientId, sections, p == null ? null : p.getUpdatedAt(), filled);
    }

    @GetMapping("/clients/{clientId}/safety-plan")
    PlanOut get(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return out(clientId, repo.findByClientId(clientId).orElse(null));
    }

    @PutMapping("/clients/{clientId}/safety-plan")
    PlanOut put(@PathVariable Long clientId, @RequestBody Map<String, Object> body) {
        clients.getOwned(current.id(), clientId);
        var p = repo.findByClientId(clientId).orElseGet(() -> {
            var n = new SafetyPlan();
            n.setTherapistId(current.id());
            n.setClientId(clientId);
            return n;
        });
        var cur = new LinkedHashMap<>(json.read(p.getSections(), Json.MAP, Map.of()));
        for (String s : SafetyPlan.SECTIONS) {
            if (body.containsKey(s)) cur.put(s, body.get(s) == null ? "" : String.valueOf(body.get(s)));
        }
        p.setSections(json.write(cur));
        return out(clientId, repo.save(p));
    }
}
