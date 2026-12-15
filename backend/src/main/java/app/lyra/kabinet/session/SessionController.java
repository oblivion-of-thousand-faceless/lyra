package app.lyra.kabinet.session;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.goal.Goal;
import app.lyra.kabinet.goal.GoalRepository;
import app.lyra.kabinet.goal.GoalUpdateRepository;
import app.lyra.kabinet.measure.Measure;
import app.lyra.kabinet.measure.MeasureRepository;
import app.lyra.kabinet.note.NoteRepository;
import app.lyra.kabinet.session.SessionDtos.*;
import app.lyra.kabinet.settings.SettingsService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
@Transactional
public class SessionController {
    private final SessionService service;
    private final SessionRepository repo;
    private final app.lyra.kabinet.appointment.AppointmentRepository appointments;
    private final ClientService clients;
    private final NoteRepository notes;
    private final ProtocolService protocols;
    private final GoalRepository goals;
    private final GoalUpdateRepository goalUpdates;
    private final MeasureRepository measures;
    private final SettingsService settings;
    private final CurrentTherapist current;

    public SessionController(SessionService service, SessionRepository repo, ClientService clients, NoteRepository notes,
                             ProtocolService protocols, GoalRepository goals, GoalUpdateRepository goalUpdates,
                             MeasureRepository measures, SettingsService settings, CurrentTherapist current, app.lyra.kabinet.appointment.AppointmentRepository appointments) {
        this.appointments = appointments;
        this.service = service;
        this.repo = repo;
        this.clients = clients;
        this.notes = notes;
        this.protocols = protocols;
        this.goals = goals;
        this.goalUpdates = goalUpdates;
        this.measures = measures;
        this.settings = settings;
        this.current = current;
    }

    @GetMapping("/clients/{clientId}/sessions")
    List<SessionOut> list(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return repo.findAllByClientIdOrderByHeldOnDescIdDesc(clientId).stream().map(service::toOut).toList();
    }

    @PostMapping("/clients/{clientId}/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    SessionOut create(@PathVariable Long clientId, @Valid @RequestBody(required = false) SessionIn in) {
        var c = clients.getOwned(current.id(), clientId);
        var prefs = settings.read(current.get());
        var s = new TherapySession();
        s.setTherapistId(current.id());
        s.setClientId(clientId);
        s.setHeldOn(in == null || in.heldOn() == null ? settings.today(current.get()) : in.heldOn());
        s.setDurationMin(in == null || in.durationMin() == null ? settings.intOf(prefs, "default_session_min") : in.durationMin());
        s.setRawNotes(in == null || in.rawNotes() == null ? "" : in.rawNotes());
        String template = in == null || in.template() == null ? String.valueOf(prefs.get("default_template")) : in.template();
        if (!NoteTemplates.known(template)) throw ApiException.unprocessable("unknown note template");
        s.setTemplate(template);
        s.setFee(c.getFeeDefault());
        return service.toOut(repo.save(s));
    }

    @GetMapping("/sessions/{id}")
    SessionOut read(@PathVariable Long id) {
        return service.toOut(service.getOwned(current.id(), id));
    }

    /** The context for the session screen: a summary of the previous one, the active goals, the latest measures. */
    @GetMapping("/sessions/{id}/context")
    Map<String, Object> context(@PathVariable Long id) {
        var s = service.getOwned(current.id(), id);
        var prev = repo.findFirstByClientIdAndHeldOnLessThanEqualAndIdNotOrderByHeldOnDescIdDesc(
                s.getClientId(), s.getHeldOn(), s.getId());
        var activeGoals = goals.findAllByClientIdOrderByStatusAscCreatedAtAsc(s.getClientId()).stream()
                .filter(g -> "active".equals(g.getStatus())).toList();
        var lastMeasures = measures.findAllByClientIdOrderByRequestedAtDesc(s.getClientId()).stream()
                .filter(m -> !m.isPending()).limit(4).toList();
        var out = new java.util.LinkedHashMap<String, Object>();
        out.put("previous", prev.map(p -> {
            var m = new java.util.LinkedHashMap<String, Object>();
            m.put("id", p.getId());
            m.put("held_on", p.getHeldOn().toString());
            m.put("template", p.getTemplate());
            var sections = service.readProtocol(p.getTemplate(), p.getProtocol());
            m.put("sections", sections == null || NoteTemplates.isBlank(sections) ? Map.of() : sections);
            m.put("raw_notes", p.getRawNotes());
            return m;
        }).orElse(null));
        out.put("goals", activeGoals.stream().map(g -> Map.<String, Object>of("id", g.getId(), "title", g.getTitle())).toList());
        out.put("measures", lastMeasures.stream().map(m -> Map.<String, Object>of("instrument", m.getInstrument(), "score", m.getScore(), "band", m.getBand(), "filled_at", m.getFilledAt().toString())).toList());
        return out;
    }

    @PatchMapping("/sessions/{id}")
    @SuppressWarnings("unchecked")
    SessionOut patch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var s = service.getOwned(current.id(), id);
        for (var e : body.entrySet()) {
            Object v = e.getValue();
            switch (e.getKey()) {
                case "held_on" -> { if (v != null) s.setHeldOn(ClientService.parseDate(v)); }
                case "duration_min" -> {
                    if (v == null) s.setDurationMin(null);
                    else {
                        int d;
                        try { d = ((Number) v).intValue(); } catch (ClassCastException ex) { throw ApiException.unprocessable("duration_min must be a number"); }
                        if (d < 0 || d > 600) throw ApiException.unprocessable("duration_min out of range");
                        s.setDurationMin(d);
                    }
                }
                case "raw_notes" -> { if (v != null) s.setRawNotes(String.valueOf(v)); }
                case "template" -> {
                    String t = String.valueOf(v);
                    if (!NoteTemplates.known(t)) throw ApiException.unprocessable("unknown note template");
                    if (!t.equals(s.getTemplate())) {
                        // template change: sections are carried over where the keys match, the rest stay empty
                        var old = service.readProtocol(s.getTemplate(), s.getProtocol());
                        s.setTemplate(t);
                        s.setProtocol(old == null ? null : service.writeProtocol(t, old));
                        s.setProtocolGenerated(null);
                    }
                }
                case "protocol" -> {
                    if (v != null && !(v instanceof Map)) throw ApiException.unprocessable("protocol must be an object");
                    if (v != null) s.setProtocol(service.writeProtocol(s.getTemplate(), (Map<String, ?>) v));
                }
                case "risk_level" -> {
                    String r = v == null ? "" : String.valueOf(v);
                    if (!r.matches("|low|medium|high")) throw ApiException.unprocessable("risk_level: invalid value");
                    s.setRiskLevel(r);
                    // risk from a session raises the level on the record (it never lowers it automatically)
                    if (r.equals("high") || (r.equals("medium") && !"high".equals(clients.getOwned(current.id(), s.getClientId()).getRiskLevel()))) {
                        var c = clients.getOwned(current.id(), s.getClientId());
                        c.setRiskLevel(r);
                    }
                }
                case "risk_note" -> s.setRiskNote(v == null ? "" : String.valueOf(v));
                case "fee" -> s.setFee(v == null ? null : ApiException.decimal(v, "fee"));
                // payment right on the session: a separate "Payments" section is no longer needed for this
                case "paid" -> {
                    if (v instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(v))) {
                        if (s.getPaidAt() == null) s.setPaidAt(Instant.now());
                        if (s.getPaidAmount() == null) s.setPaidAmount(s.getFee());
                    } else {
                        s.setPaidAt(null);
                        s.setPaidAmount(null);
                    }
                }
                case "paid_amount" -> {
                    if (v == null) s.setPaidAmount(null);
                    else {
                        BigDecimal amount;
                        try { amount = new BigDecimal(String.valueOf(v)); } catch (NumberFormatException ex) { throw ApiException.unprocessable("paid_amount must be a number"); }
                        if (amount.signum() < 0) throw ApiException.unprocessable("paid_amount must not be negative");
                        s.setPaidAmount(amount);
                        if (s.getPaidAt() == null) s.setPaidAt(Instant.now());
                    }
                }
                default -> { }
            }
        }
        return service.toOut(repo.save(s));
    }

    /**
     * Structures raw_notes (plus the notes attached to the session) into the template's sections.
     * The generated result always lands in protocol_generated; it goes into protocol only if that is
     * empty or overwrite=true: the therapist's edits are worth more than any generation.
     */
    /*
     * Deliberately outside a transaction: `protocols.generate` may spend a minute at Anthropic, and this
     * class is `@Transactional`, so that minute was a pooled connection held — the same rule the
     * companion app, the mail queue and the news feed all obey. Each read below opens its own, and the
     * save at the end merges a detached entity.
     */
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    @PostMapping("/sessions/{id}/protocol/generate")
    GenerateOut generate(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean overwrite) {
        var s = service.getOwned(current.id(), id);
        var parts = new ArrayList<String>();
        parts.add(s.getRawNotes().strip());
        // memos (kind=memo) are the therapist's private context and do not go into the generation input
        notes.findAllBySessionIdAndKindOrderByCapturedAtAsc(s.getId(), "note").forEach(n -> parts.add(n.getText().strip()));
        String raw = String.join("\n", parts).strip();
        if (raw.isEmpty()) throw ApiException.unprocessable("nothing to structure: notes are empty");

        var t = current.get();
        boolean aiAllowed = Boolean.TRUE.equals(settings.read(t).get("ai_enabled"));
        var ctx = buildContext(s);
        var result = protocols.generate(t, s, raw, ctx, aiAllowed);
        s.setProtocolGenerated(service.writeProtocol(s.getTemplate(), result.protocol()));
        s.setProtocolSource(result.source());
        if (overwrite || NoteTemplates.isBlank(service.readProtocol(s.getTemplate(), s.getProtocol()))) {
            s.setProtocol(service.writeProtocol(s.getTemplate(), result.protocol()));
        }
        return new GenerateOut(service.toOut(repo.save(s)), result.source(), result.reason());
    }

    ProtocolGenerator.Context buildContext(TherapySession s) {
        String prev = repo.findFirstByClientIdAndHeldOnLessThanEqualAndIdNotOrderByHeldOnDescIdDesc(
                        s.getClientId(), s.getHeldOn(), s.getId())
                .map(service::brief).orElse("");
        String g = goals.findAllByClientIdOrderByStatusAscCreatedAtAsc(s.getClientId()).stream()
                .filter(x -> "active".equals(x.getStatus())).map(Goal::getTitle).map(x -> "- " + x).collect(Collectors.joining("\n"));
        String m = measures.findAllByClientIdOrderByRequestedAtDesc(s.getClientId()).stream().filter(x -> !x.isPending()).limit(4)
                .map(x -> x.getInstrument().toUpperCase() + " " + x.getScore() + " (" + x.getBand() + ", " + x.getFilledAt().toString().substring(0, 10) + ")")
                .collect(Collectors.joining("\n"));
        return new ProtocolGenerator.Context(prev, g, m);
    }

    @DeleteMapping("/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id) {
        var s = service.getOwned(current.id(), id);
        // A session started from a meeting marked that meeting held. Deleting the session left it held:
        // the client card's «Наступна зустріч» silently skipped to the one after, and nothing on the
        // page said the calendar had changed at all. The meeting goes back to planned with the note.
        appointments.findBySessionId(s.getId()).ifPresent(a -> {
            a.setSessionId(null);
            if ("held".equals(a.getStatus())) a.setStatus("planned");
            appointments.save(a);
        });
        repo.delete(s);
        repo.flush();
    }
}
