package app.lyra.kabinet.appointment;

import app.lyra.kabinet.appointment.AppointmentDtos.*;
import app.lyra.kabinet.client.Client;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.session.SessionRepository;
import app.lyra.kabinet.session.TherapySession;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/appointments")
@Transactional
public class AppointmentController {
    private final AppointmentRepository repo;
    private final ClientService clients;
    private final ClientRepository clientRepo;
    private final SessionRepository sessions;
    private final CurrentTherapist current;
    private final ScheduleService schedule;
    private final ChangeRequestRepository requests;
    private final app.lyra.kabinet.therapist.TherapistRepository therapists;

    public AppointmentController(AppointmentRepository repo, ClientService clients, ClientRepository clientRepo,
                                 SessionRepository sessions, CurrentTherapist current, ScheduleService schedule,
                                 ChangeRequestRepository requests,
                                 app.lyra.kabinet.therapist.TherapistRepository therapists) {
        this.repo = repo;
        this.clients = clients;
        this.clientRepo = clientRepo;
        this.sessions = sessions;
        this.current = current;
        this.schedule = schedule;
        this.requests = requests;
        this.therapists = therapists;
    }

    private app.lyra.kabinet.therapist.Therapist me() {
        return therapists.findById(current.id()).orElseThrow();
    }

    public AppointmentOut out(Appointment a) {
        String name = clientRepo.findById(a.getClientId()).map(Client::getName).orElse("");
        return new AppointmentOut(a.getId(), a.getClientId(), name, a.getSessionId(), a.getStartsAt(), a.getEndsAt(),
                a.getStatus(), a.getKind(), a.getLocation(), a.getNote(), a.getSeriesId(), a.getReminderSentAt());
    }

    Appointment owned(Long id) {
        return repo.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("appointment"));
    }

    /**
     * The grid, between two instants.
     *
     * Not the meetings of archived cards: archiving is putting a file away, and a ghost hour for
     * somebody who is no longer in the list is a meeting the therapist cannot act on without first
     * finding out why it is there. The rows survive — unarchiving brings them back with the card —
     * and one client's own card still shows everything when it is asked for by id.
     */
    @GetMapping
    List<AppointmentOut> list(@RequestParam Instant from, @RequestParam Instant to,
                              @RequestParam(name = "client_id", required = false) Long clientId) {
        var rows = repo.findAllByTherapistIdAndStartsAtBetweenOrderByStartsAt(current.id(), from, to);
        if (clientId != null) {
            rows = rows.stream().filter(a -> a.getClientId().equals(clientId)).toList();
        } else {
            var live = clientRepo.findAllByTherapistIdAndArchivedAtIsNull(current.id())
                    .stream().map(app.lyra.kabinet.client.Client::getId).collect(java.util.stream.Collectors.toSet());
            rows = rows.stream().filter(a -> live.contains(a.getClientId())).toList();
        }
        return rows.stream().map(this::out).toList();
    }

    /** Creates a single appointment or a series (repeat_weeks weekly copies sharing the same series_id). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    List<AppointmentOut> create(@Valid @RequestBody AppointmentIn in) {
        clients.getOwned(current.id(), in.clientId());
        int duration = in.durationMin() == null ? 50 : in.durationMin();
        int repeats = in.repeatWeeks() == null ? 0 : in.repeatWeeks();
        var created = new ArrayList<Appointment>();
        var policy = schedule.policy(me());
        Long seriesId = null;
        for (int i = 0; i <= repeats; i++) {
            var a = new Appointment();
            a.setTherapistId(current.id());
            a.setClientId(in.clientId());
            a.setStartsAt(in.startsAt().plus(Duration.ofDays(7L * i)));
            a.setEndsAt(a.getStartsAt().plus(Duration.ofMinutes(duration)));
            a.setKind(in.kind() == null ? "" : in.kind());
            a.setLocation(in.location() == null ? "" : in.location());
            a.setNote(in.note() == null ? "" : in.note());
            a.setSeriesId(seriesId);
            // the client is shown a deadline, so it is stamped now rather than derived later from a
            // policy that may have changed in the meantime
            schedule.freeze(a, policy);
            a = repo.save(a);
            if (repeats > 0 && seriesId == null) {
                seriesId = a.getId();
                a.setSeriesId(seriesId);
                a = repo.save(a);
            }
            created.add(a);
        }
        return created.stream().map(this::out).toList();
    }

    /**
     * A PATCH body is a map of whatever was sent, so every value here is a stranger. Parsing one with
     * `Instant.parse` or casting it to `Number` answered 500 for `"tomorrow"`, for `null` and for a
     * number sent as a string — an internal error for a caller's typo. They are 422s.
     */
    private static Instant instant(Object v) {
        try { return Instant.parse(String.valueOf(v)); }
        catch (RuntimeException e) { throw ApiException.unprocessable("starts_at: an ISO-8601 instant"); }
    }

    private static int number(Object v) {
        if (v instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(v).strip()); }
        catch (RuntimeException e) { throw ApiException.unprocessable("duration_min: a number of minutes"); }
    }

    @PatchMapping("/{id}")
    AppointmentOut patch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var a = owned(id);
        for (var e : body.entrySet()) {
            Object v = e.getValue();
            switch (e.getKey()) {
                case "starts_at" -> {
                    Instant s = instant(v);
                    long minutes = Duration.between(a.getStartsAt(), a.getEndsAt()).toMinutes();
                    a.setStartsAt(s);
                    a.setEndsAt(s.plus(Duration.ofMinutes(minutes)));
                    schedule.freeze(a, schedule.policy(me()));
                    // whoever asked about the old time is asking about a meeting that no longer exists
                    schedule.staleFor(java.util.List.of(a.getId()));
                }
                case "duration_min" -> {
                    int d = number(v);
                    if (d < 5 || d > 600) throw ApiException.unprocessable("duration_min out of range");
                    a.setEndsAt(a.getStartsAt().plus(Duration.ofMinutes(d)));
                }
                case "status" -> {
                    String s = String.valueOf(v);
                    if (!s.matches(AppointmentDtos.STATUSES)) throw ApiException.unprocessable("status: invalid value");
                    a.setStatus(s);
                    // a meeting that happened draws from whatever the client paid for in advance
                    schedule.drawFromPackage(a);
                    // and one that is no longer planned cannot be moved: whoever asked is asking about
                    // something that does not exist any more
                    if (!"planned".equals(s)) schedule.staleFor(java.util.List.of(a.getId()));
                }
                case "kind" -> {
                    String s = v == null ? "" : String.valueOf(v);
                    if (!s.matches(AppointmentDtos.KINDS)) throw ApiException.unprocessable("kind: invalid value");
                    a.setKind(s);
                }
                case "location" -> a.setLocation(v == null ? "" : String.valueOf(v));
                case "note" -> a.setNote(v == null ? "" : String.valueOf(v));
                default -> { }
            }
        }
        return out(repo.save(a));
    }

    /**
     * "Session from appointment": creates a session on the appointment's date with its duration and the
     * client's rate, and marks the appointment as held. Calling it again returns the same session.
     */
    @PostMapping("/{id}/session")
    Map<String, Object> toSession(@PathVariable Long id) {
        var a = owned(id);
        if (a.getSessionId() != null) return Map.of("session_id", a.getSessionId(), "appointment_id", a.getId());
        var c = clients.getOwned(current.id(), a.getClientId());
        var s = new TherapySession();
        s.setTherapistId(current.id());
        s.setClientId(a.getClientId());
        // in the practice's zone, not UTC: a 00:30 meeting in Kyiv was filed under the previous day,
        // and then every screen that groups sessions by date put it in the wrong week
        s.setHeldOn(LocalDate.ofInstant(a.getStartsAt(), schedule.zoneOf(me())));
        s.setDurationMin((int) Duration.between(a.getStartsAt(), a.getEndsAt()).toMinutes());
        s.setFee(c.getFeeDefault());
        s.setStartedAt(a.getStartsAt());
        s = sessions.save(s);
        a.setSessionId(s.getId());
        a.setStatus("held");
        schedule.drawFromPackage(a);
        repo.save(a);
        return Map.of("session_id", s.getId(), "appointment_id", a.getId());
    }

    /** What clients have asked for and nobody has answered yet — the therapist's own queue. */
    @GetMapping("/requests")
    List<Map<String, Object>> pending() {
        return requests.findAllByTherapistIdAndStatusOrderByCreatedAtAsc(current.id(), "pending").stream()
                .map(r -> {
                    var a = repo.findById(r.getAppointmentId()).orElse(null);
                    Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("id", r.getId());
                    m.put("appointment_id", r.getAppointmentId());
                    m.put("client_id", r.getClientId());
                    m.put("client_name", clientRepo.findById(r.getClientId()).map(Client::getName).orElse(""));
                    m.put("kind", r.getKind());
                    m.put("proposed_at", r.getProposedAt());
                    m.put("seen_starts_at", r.getSeenStartsAt());
                    m.put("starts_at", a == null ? null : a.getStartsAt());
                    m.put("note", r.getNote());
                    m.put("created_at", r.getCreatedAt());
                    return m;
                }).toList();
    }

    /**
     * Acknowledging what the policy already did: it stops being news, and the day screen clears.
     *
     * Only the rows the screen actually showed. Marking everything unseen meant a list capped at ten
     * quietly buried the eleventh and every one after it — the signal this table exists to carry,
     * discarded by the button that was supposed to acknowledge it.
     */
    @PostMapping("/changes/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void seen(@RequestBody(required = false) Map<String, Object> body) {
        var now = Instant.now();
        var ids = body == null ? null : body.get("ids");
        var shown = ids instanceof List<?> list
                ? list.stream().filter(Number.class::isInstance).map(x -> ((Number) x).longValue()).toList()
                : null;
        requests.findAllByTherapistIdAndSelfServiceTrueAndSeenByTherapistAtIsNullOrderByDecidedAtDesc(current.id())
                .stream()
                .filter(r -> shown == null || shown.contains(r.getId()))
                .forEach(r -> { r.setSeenByTherapistAt(now); requests.save(r); });
    }

    /** Accepting applies the change; declining leaves the calendar alone. Both close the request. */
    @PostMapping("/requests/{id}/{decision}")
    Map<String, Object> decide(@PathVariable Long id, @PathVariable String decision) {
        if (!decision.matches("accept|decline")) throw ApiException.unprocessable("decision");
        var r = requests.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("request"));
        var a = owned(r.getAppointmentId());
        var done = schedule.decide(r, a, "accept".equals(decision), me());
        return Map.of("id", done.getId(), "status", done.getStatus(), "appointment", out(a));
    }

    /** scope=one — only this one; scope=series — this one and every following appointment in the series. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id, @RequestParam(defaultValue = "one") String scope) {
        var a = owned(id);
        if ("series".equals(scope) && a.getSeriesId() != null) {
            // scoped by therapist like every other query: `series_id` is only ever one of our own
            // appointments today, but a query without the predicate is a hole waiting for the day it is
            var tail = repo.findAllBySeriesIdAndTherapistIdAndStartsAtGreaterThanEqual(
                    a.getSeriesId(), current.id(), a.getStartsAt());
            // the foreign key would cascade the pending requests away without a trace; they are closed
            schedule.staleFor(tail.stream().map(Appointment::getId).toList());
            repo.deleteAll(tail);
        } else {
            schedule.staleFor(java.util.List.of(a.getId()));
            repo.delete(a);
        }
    }
}
