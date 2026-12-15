package app.lyra.kabinet.homework;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.homework.HomeworkDtos.*;
import app.lyra.kabinet.session.SessionService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
@Transactional
public class HomeworkController {
    private final HomeworkRepository repo;
    private final HomeworkService service;
    private final ClientService clients;
    private final SessionService sessions;
    private final CurrentTherapist current;

    public HomeworkController(HomeworkRepository repo, HomeworkService service, ClientService clients,
                              SessionService sessions, CurrentTherapist current) {
        this.repo = repo;
        this.service = service;
        this.clients = clients;
        this.sessions = sessions;
        this.current = current;
    }

    @GetMapping("/clients/{clientId}/homework")
    List<HomeworkOut> list(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return HomeworkService.ordered(repo.findAllByClientId(clientId)).stream().map(HomeworkOut::of).toList();
    }

    @PostMapping("/clients/{clientId}/homework")
    @ResponseStatus(HttpStatus.CREATED)
    HomeworkOut create(@PathVariable Long clientId, @Valid @RequestBody HomeworkIn in) {
        clients.getOwned(current.id(), clientId);
        if (in.sessionId() != null) {
            var s = sessions.getOwned(current.id(), in.sessionId());
            if (!s.getClientId().equals(clientId)) throw ApiException.unprocessable("session belongs to another client");
        }
        var h = new Homework();
        h.setTherapistId(current.id());
        h.setClientId(clientId);
        h.setSessionId(in.sessionId());
        h.setText(in.text().strip());
        h.setDueOn(in.dueOn());
        return HomeworkOut.of(repo.save(h));
    }

    /** A draft from the protocol → homework items. Items with the same text within this session are not duplicated. */
    @PostMapping("/sessions/{sessionId}/homework/from-draft")
    @ResponseStatus(HttpStatus.CREATED)
    List<HomeworkOut> fromDraft(@PathVariable Long sessionId) {
        var s = sessions.getOwned(current.id(), sessionId);
        var protocol = sessions.readProtocol(s.getTemplate(), s.getProtocol());
        var items = DraftSplitter.split(protocol == null ? "" : protocol.get("homework_draft"));
        if (items.isEmpty()) throw ApiException.unprocessable("homework draft is empty");
        Set<String> existing = repo.findAllBySessionId(s.getId()).stream().map(Homework::getText).collect(Collectors.toSet());
        var created = new ArrayList<HomeworkOut>();
        for (String text : items) {
            if (existing.contains(text)) continue;
            var h = new Homework();
            h.setTherapistId(current.id());
            h.setClientId(s.getClientId());
            h.setSessionId(s.getId());
            h.setText(text);
            created.add(HomeworkOut.of(repo.save(h)));
        }
        return created;
    }

    @PatchMapping("/homework/{id}")
    HomeworkOut patch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var h = service.getOwned(current.id(), id);
        if (body.containsKey("text")) {
            String text = body.get("text") == null ? "" : String.valueOf(body.get("text")).strip();
            if (text.isEmpty()) throw ApiException.unprocessable("text must not be blank");
            h.setText(text);
        }
        if (body.containsKey("due_on")) {
            Object v = body.get("due_on");
            h.setDueOn(v == null ? null : ClientService.parseDate(v));
        }
        return HomeworkOut.of(repo.save(h));
    }

    @PostMapping("/homework/{id}/toggle")
    HomeworkOut toggle(@PathVariable Long id) {
        var h = service.getOwned(current.id(), id);
        h.toggle("therapist");
        return HomeworkOut.of(repo.save(h));
    }

    @DeleteMapping("/homework/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id) {
        repo.delete(service.getOwned(current.id(), id));
    }
}
