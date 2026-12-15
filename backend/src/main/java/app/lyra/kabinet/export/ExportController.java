package app.lyra.kabinet.export;

import app.lyra.kabinet.access.AccessDtos;
import app.lyra.kabinet.audit.AuditService;
import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.homework.HomeworkDtos.HomeworkOut;
import app.lyra.kabinet.homework.HomeworkRepository;
import app.lyra.kabinet.homework.HomeworkService;
import app.lyra.kabinet.intake.ConsentRepository;
import app.lyra.kabinet.intake.IntakeDtos.ConsentOut;
import app.lyra.kabinet.intake.IntakeDtos.IntakeOut;
import app.lyra.kabinet.intake.IntakeRepository;
import app.lyra.kabinet.note.NoteDtos.NoteOut;
import app.lyra.kabinet.note.NoteRepository;
import app.lyra.kabinet.session.SessionRepository;
import app.lyra.kabinet.session.SessionService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Exporting everything about a client as a single JSON — the GDPR "right to a copy of the data",
 * both for the therapist and for the client through the therapist. Deletion is DELETE /api/clients/{id}.
 */
@RestController
@RequestMapping("/api")
@Transactional(readOnly = true)
public class ExportController {
    private final ClientService clients;
    private final IntakeRepository intakes;
    private final SessionRepository sessions;
    private final SessionService sessionService;
    private final NoteRepository notes;
    private final HomeworkRepository homework;
    private final ConsentRepository consents;
    private final CurrentTherapist current;
    private final AuditService audit;
    private final ExportService everything;

    public ExportController(ClientService clients, IntakeRepository intakes, SessionRepository sessions,
                            SessionService sessionService, NoteRepository notes, HomeworkRepository homework,
                            ConsentRepository consents, CurrentTherapist current, AuditService audit,
                            ExportService everything) {
        this.everything = everything;
        this.clients = clients;
        this.intakes = intakes;
        this.sessions = sessions;
        this.sessionService = sessionService;
        this.notes = notes;
        this.homework = homework;
        this.consents = consents;
        this.current = current;
        this.audit = audit;
    }

    @GetMapping("/clients/{clientId}/export")
    @Transactional
    public ResponseEntity<Map<String, Object>> export(@PathVariable Long clientId, HttpServletRequest req) {
        var c = clients.getOwned(current.id(), clientId);
        audit.log(current.id(), clientId, "export_client", req);
        var body = new LinkedHashMap<String, Object>();
        body.put("client", clients.out(c, false));
        body.put("intake", intakes.findByClientId(clientId).map(IntakeOut::of).orElse(null));
        body.put("sessions", sessions.findAllByClientIdOrderByHeldOnDescIdDesc(clientId).stream()
                .sorted(Comparator.comparing(s -> s.getHeldOn())).map(sessionService::toOut).toList());
        body.put("notes", notes.findAllByTherapistIdAndClientIdOrderByCapturedAtDescIdDesc(current.id(), clientId).stream()
                .sorted(Comparator.comparing(n -> n.getCapturedAt())).map(NoteOut::of).toList());
        body.put("homework", HomeworkService.ordered(homework.findAllByClientId(clientId)).stream()
                .sorted(Comparator.comparing(h -> h.getId())).map(HomeworkOut::of).toList());
        body.put("consents", consents.findAllByClientIdOrderByGrantedAtDescIdDesc(clientId).stream()
                .sorted(Comparator.comparing(x -> x.getId())).map(ConsentOut::of).toList());
        everything.addEverythingElse(body, clientId);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"client-" + clientId + ".json\"")
                .body(body);
    }
}
