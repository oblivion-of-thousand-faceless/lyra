package app.lyra.kabinet.note;

import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.note.NoteDtos.*;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notes")
public class NoteController {
    private final NoteService service;
    private final NoteRepository repo;
    private final CurrentTherapist current;
    private final TransactionTemplate tx;

    public NoteController(NoteService service, NoteRepository repo, CurrentTherapist current, TransactionTemplate tx) {
        this.service = service;
        this.repo = repo;
        this.current = current;
        this.tx = tx;
    }

    @GetMapping
    @Transactional(readOnly = true)
    List<NoteOut> list(@RequestParam(defaultValue = "false") boolean unattached,
                       @RequestParam(required = false) Long clientId,
                       @RequestParam(name = "client_id", required = false) Long clientIdSnake,
                       @RequestParam(defaultValue = "") String q,
                       @RequestParam(required = false) String kind) {
        Long cid = clientId != null ? clientId : clientIdSnake;
        if (kind != null && !kind.matches(NoteDtos.KINDS)) throw ApiException.unprocessable("kind: invalid value");
        return service.list(current.id(), unattached, cid, q, kind).stream().map(NoteOut::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    NoteOut create(@Valid @RequestBody NoteIn in) {
        return NoteOut.of(service.upsert(current.id(), in));
    }

    /**
     * Syncing the offline queue: each item in its own transaction, so a failure
     * in one does not bring down the rest — otherwise a single broken note would block the queue.
     */
    @PostMapping("/batch")
    List<BatchResult> batch(@RequestBody List<NoteIn> items) {
        Long therapistId = current.id();
        var out = new ArrayList<BatchResult>();
        for (NoteIn item : items) {
            try {
                Note n = tx.execute(status -> service.upsert(therapistId, item));
                out.add(new BatchResult(n.getClientUuid(), NoteOut.of(n), null));
            } catch (ApiException e) {
                out.add(new BatchResult(item.clientUuid() == null ? "" : item.clientUuid(), null, e.getMessage()));
            }
        }
        return out;
    }

    @PatchMapping("/{id}")
    @Transactional
    NoteOut patch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var n = service.getOwned(current.id(), id);
        if (body.containsKey("text")) {
            Object v = body.get("text");
            String text = v == null ? "" : String.valueOf(v);
            if (text.isBlank()) throw ApiException.unprocessable("text must not be blank");
            n.setText(text.stripTrailing());
        }
        if (body.containsKey("kind")) {
            String kind = String.valueOf(body.get("kind"));
            if (!kind.matches(NoteDtos.KINDS)) throw ApiException.unprocessable("kind: invalid value");
            n.setKind(kind);
        }
        return NoteOut.of(repo.save(n));
    }

    @PostMapping("/{id}/attach")
    @Transactional
    NoteOut attach(@PathVariable Long id, @RequestBody NoteAttach in) {
        return NoteOut.of(service.attach(current.id(), service.getOwned(current.id(), id), in.clientId(), in.sessionId()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void delete(@PathVariable Long id) {
        repo.delete(service.getOwned(current.id(), id));
    }
}
