package app.lyra.kabinet.goal;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.goal.GoalDtos.*;
import app.lyra.kabinet.session.SessionService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Treatment goals and the progress against them — the "golden thread" between sessions. */
@RestController
@RequestMapping("/api")
@Transactional
public class GoalController {
    private final GoalRepository goals;
    private final GoalUpdateRepository updates;
    private final ClientService clients;
    private final SessionService sessions;
    private final CurrentTherapist current;

    public GoalController(GoalRepository goals, GoalUpdateRepository updates, ClientService clients,
                          SessionService sessions, CurrentTherapist current) {
        this.goals = goals;
        this.updates = updates;
        this.clients = clients;
        this.sessions = sessions;
        this.current = current;
    }

    public GoalOut out(Goal g) {
        var ups = updates.findAllByGoalIdOrderByAtAsc(g.getId()).stream().map(UpdateOut::of).toList();
        Integer last = ups.isEmpty() ? null : ups.getLast().score();
        return new GoalOut(g.getId(), g.getClientId(), g.getTitle(), g.getDescription(), g.getStatus(), g.getTargetOn(),
                g.getClosedAt(), g.getCreatedAt(), last, ups, g.isVisibleToClient(), g.getCreatedBy());
    }

    Goal owned(Long id) {
        return goals.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("goal"));
    }

    @GetMapping("/clients/{clientId}/goals")
    List<GoalOut> list(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return goals.findAllByClientIdOrderByStatusAscCreatedAtAsc(clientId).stream().map(this::out).toList();
    }

    @PostMapping("/clients/{clientId}/goals")
    @ResponseStatus(HttpStatus.CREATED)
    GoalOut create(@PathVariable Long clientId, @Valid @RequestBody GoalIn in) {
        clients.getOwned(current.id(), clientId);
        var g = new Goal();
        g.setTherapistId(current.id());
        g.setClientId(clientId);
        g.setTitle(in.title().strip());
        g.setDescription(in.description() == null ? "" : in.description());
        g.setTargetOn(in.targetOn());
        g.setVisibleToClient(Boolean.TRUE.equals(in.visibleToClient()));
        return out(goals.save(g));
    }

    @PatchMapping("/goals/{id}")
    GoalOut patch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var g = owned(id);
        for (var e : body.entrySet()) {
            Object v = e.getValue();
            switch (e.getKey()) {
                case "title" -> {
                    String t = v == null ? "" : String.valueOf(v).strip();
                    if (t.isEmpty()) throw ApiException.unprocessable("title must not be blank");
                    g.setTitle(t);
                }
                case "description" -> g.setDescription(v == null ? "" : String.valueOf(v));
                case "visible_to_client" -> g.setVisibleToClient(Boolean.TRUE.equals(v));
                case "target_on" -> g.setTargetOn(v == null ? null : app.lyra.kabinet.client.ClientService.parseDate(v));
                case "status" -> {
                    String s = String.valueOf(v);
                    if (!s.matches("active|achieved|dropped")) throw ApiException.unprocessable("status: invalid value");
                    g.setStatus(s);
                    g.setClosedAt(s.equals("active") ? null : Instant.now());
                }
                default -> { }
            }
        }
        return out(goals.save(g));
    }

    /** A progress rating of 0–10, usually from a session (session_id) — that is what ties the note and the goal together. */
    @PostMapping("/goals/{id}/updates")
    @ResponseStatus(HttpStatus.CREATED)
    GoalOut addUpdate(@PathVariable Long id, @Valid @RequestBody UpdateIn in) {
        var g = owned(id);
        if (in.sessionId() != null) {
            var s = sessions.getOwned(current.id(), in.sessionId());
            if (!s.getClientId().equals(g.getClientId())) throw ApiException.unprocessable("session belongs to another client");
        }
        var u = new GoalUpdate();
        u.setGoalId(g.getId());
        u.setSessionId(in.sessionId());
        u.setScore(in.score());
        u.setNote(in.note() == null ? "" : in.note());
        updates.save(u);
        return out(g);
    }

    @DeleteMapping("/goals/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id) {
        goals.delete(owned(id));
    }
}
