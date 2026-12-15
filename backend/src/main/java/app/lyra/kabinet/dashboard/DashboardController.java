package app.lyra.kabinet.dashboard;

import app.lyra.kabinet.appointment.Appointment;
import app.lyra.kabinet.appointment.AppointmentController;
import app.lyra.kabinet.appointment.AppointmentRepository;
import app.lyra.kabinet.client.Client;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.feed.FeedService;
import app.lyra.kabinet.message.MessageService;
import app.lyra.kabinet.note.NoteDtos.NoteOut;
import app.lyra.kabinet.note.NoteRepository;
import app.lyra.kabinet.session.SessionRepository;
import app.lyra.kabinet.session.SessionService;
import app.lyra.kabinet.session.TherapySession;
import app.lyra.kabinet.settings.SettingsService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The "My day" screen: one response for the whole screen. The centrepiece is the nearest appointment
 * together with the preparation for it (the same block as a client's tab in the feed),
 * then the rest of the day and the sessions after which nothing was written down.
 *
 * The attention rules are no longer served as a separate list: they live in the feed,
 * right next to the client they concern.
 */
@RestController
@Transactional(readOnly = true)
public class DashboardController {
    private final AppointmentRepository appointments;
    private final AppointmentController appointmentOut;
    private final NoteRepository notes;
    private final ClientRepository clients;
    private final SessionRepository sessions;
    private final SessionService sessionService;
    private final SettingsService settings;
    private final CurrentTherapist current;
    private final FeedService feed;
    private final MessageService messages;
    private final app.lyra.kabinet.appointment.ChangeRequestRepository changeRequests;

    public DashboardController(AppointmentRepository appointments, AppointmentController appointmentOut,
                               NoteRepository notes, ClientRepository clients, SessionRepository sessions,
                               SessionService sessionService, SettingsService settings, CurrentTherapist current, FeedService feed,
                               MessageService messages,
                               app.lyra.kabinet.appointment.ChangeRequestRepository changeRequests) {
        this.appointments = appointments;
        this.appointmentOut = appointmentOut;
        this.notes = notes;
        this.clients = clients;
        this.sessions = sessions;
        this.sessionService = sessionService;
        this.settings = settings;
        this.current = current;
        this.feed = feed;
        this.messages = messages;
        this.changeRequests = changeRequests;
    }

    @GetMapping("/api/today")
    Map<String, Object> today(@RequestParam(required = false) String date) {
        Long tid = current.id();
        var prefs = settings.read(current.get());
        ZoneId zone = ZoneId.of(String.valueOf(prefs.getOrDefault("timezone", "Europe/Kyiv")));
        LocalDate day = date == null ? LocalDate.now(zone) : ApiException.date(date, "date");
        Instant from = day.atStartOfDay(zone).toInstant();
        Instant to = day.plusDays(1).atStartOfDay(zone).toInstant();

        var active = clients.findAllByTherapistIdAndArchivedAtIsNull(tid);
        List<Long> activeIds = active.stream().map(Client::getId).toList();
        // An archived card is a file put away: its meetings, its questions and its face leave the day
        // screen with it. They are still in the calendar and in the card itself — this is the screen
        // that says "what is my day", and a closed file is not part of it.
        var todays = appointments.findAllByTherapistIdAndStartsAtBetweenOrderByStartsAt(tid, from, to)
                .stream().filter(a -> activeIds.contains(a.getClientId())).toList();

        // the sessions tied to the day's appointments, in a single query: the state of the note and of the payment
        Map<Long, TherapySession> byId = new HashMap<>();
        var sessionIds = todays.stream().map(Appointment::getSessionId).filter(Objects::nonNull).toList();
        if (!sessionIds.isEmpty()) sessions.findAllById(sessionIds).forEach(s -> byId.put(s.getId(), s));

        var rows = new ArrayList<Map<String, Object>>();
        for (Appointment a : todays) {
            var row = new LinkedHashMap<String, Object>();
            row.put("appointment", appointmentOut.out(a));
            TherapySession s = a.getSessionId() == null ? null : byId.get(a.getSessionId());
            row.put("note_status", noteStatus(s));
            // null means "no fee has been set", which is not the same as "not paid"
            row.put("paid", s == null || s.getFee() == null ? null : s.getPaidAt() != null);
            rows.add(row);
        }

        var out = new LinkedHashMap<String, Object>();
        out.put("date", day.toString());
        out.put("appointments", rows);
        out.put("next_appointment", nextAppointment(tid, todays, byId, active, activeIds, prefs, day, zone));
        out.put("notes_missing", notesMissing(tid, active, activeIds, day));
        var unfiled = notes.findAllByTherapistIdAndClientIdIsNullOrderByCapturedAtDescIdDesc(tid);
        out.put("unfiled", unfiled.stream().limit(20).map(NoteOut::of).toList());
        out.put("unfiled_count", unfiled.size());
        out.put("active_clients", active.size());
        out.put("unread_messages", messages.unreadFromClients(tid));
        // a client asking to move or cancel a meeting is waiting for an answer from a person, not from
        // a system: it belongs on the day screen next to the unread messages, not buried in a calendar
        // …and not from somebody whose card has been archived: a question from a closed file is not a
        // question anybody is going to answer, and it sat at the top of the day screen for ever
        out.put("session_requests", changeRequests.findAllByTherapistIdAndStatusOrderByCreatedAtAsc(tid, "pending").stream()
                .map(r -> Map.entry(r, clients.findById(r.getClientId())))
                .filter(e -> e.getValue().map(c -> c.getArchivedAt() == null).orElse(false))
                .map(e -> {
                    var r = e.getKey();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.getId());
                    m.put("appointment_id", r.getAppointmentId());
                    m.put("client_id", r.getClientId());
                    m.put("client_name", e.getValue().map(app.lyra.kabinet.client.Client::getName).orElse(""));
                    m.put("kind", r.getKind());
                    m.put("proposed_at", r.getProposedAt());
                    m.put("seen_starts_at", r.getSeenStartsAt());
                    m.put("note", r.getNote());
                    return m;
                }).toList());
        // and what the policy already answered on their behalf, until they have seen it
        var unseenChanges = changeRequests
                .findAllByTherapistIdAndSelfServiceTrueAndSeenByTherapistAtIsNullOrderByDecidedAtDesc(tid);
        out.put("session_changes_total", unseenChanges.size());
        out.put("session_changes", unseenChanges.stream()
                .limit(10)
                .map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.getId());
                    m.put("client_id", r.getClientId());
                    m.put("client_name", clients.findById(r.getClientId()).map(app.lyra.kabinet.client.Client::getName).orElse(""));
                    m.put("kind", r.getKind());
                    m.put("was", r.getSeenStartsAt());
                    m.put("now", r.getProposedAt());
                    m.put("at", r.getDecidedAt());
                    return m;
                }).toList());
        return out;
    }

    /**
     * The main block of the screen: the nearest appointment that is still ahead or under way, along with its preparation.
     * If all of the day's appointments are already past, we show the nearest one on the next day: at nine in the evening
     * a therapist needs tomorrow's first session, not an empty space.
     */
    private Map<String, Object> nextAppointment(Long tid, List<Appointment> todays, Map<Long, TherapySession> byId,
                                                List<Client> active, List<Long> activeIds,
                                                Map<String, Object> prefs, LocalDate day, ZoneId zone) {
        if (activeIds.isEmpty()) return null;
        Instant now = Instant.now();
        var next = todays.stream()
                .filter(a -> !"cancelled".equals(a.getStatus()) && !"no_show".equals(a.getStatus()))
                .filter(a -> activeIds.contains(a.getClientId()))
                .filter(a -> a.getEndsAt() == null ? a.getStartsAt().isAfter(now.minus(Duration.ofHours(2)))
                        : a.getEndsAt().isAfter(now))
                .findFirst()
                .orElseGet(() -> appointments.nextPlanned(tid, now, activeIds, org.springframework.data.domain.Limit.of(1))
                        .stream().findFirst().orElse(null));
        if (next == null) return null;

        var client = active.stream().filter(c -> c.getId().equals(next.getClientId())).findFirst().orElse(null);
        TherapySession session = next.getSessionId() == null ? null
                : byId.computeIfAbsent(next.getSessionId(), id -> sessions.findById(id).orElse(null));
        var m = new LinkedHashMap<String, Object>();
        m.put("appointment_id", next.getId());
        m.put("client_id", next.getClientId());
        m.put("starts_at", next.getStartsAt());
        m.put("kind", next.getKind());
        m.put("session_id", next.getSessionId());
        m.put("note_status", noteStatus(session));
        // the preparation is the same block as a client's tab in the feed
        m.put("prep", client == null ? null
                : feed.rows(tid, List.of(client), prefs, day, zone).stream().findFirst().orElse(null));
        return m;
    }

    /** none — there is no session yet; empty — there is one, but nothing has been written; written — there is text. */
    private String noteStatus(TherapySession s) {
        return s == null ? "none" : sessionService.hasNote(s) ? "written" : "empty";
    }

    /** Sessions after which nothing was written, oldest first: those are the ones most at risk of being lost. */
    private Map<String, Object> notesMissing(Long tid, List<Client> active, List<Long> activeIds, LocalDate day) {
        if (activeIds.isEmpty()) return Map.of("items", List.of(), "total", 0);
        Map<Long, String> names = active.stream().collect(Collectors.toMap(Client::getId, Client::getName));
        var all = sessions.withoutRawNotes(tid, activeIds, day).stream().filter(s -> !sessionService.hasNote(s)).toList();
        var items = all.stream().limit(10)
                .map(s -> Map.<String, Object>of(
                        "session_id", s.getId(),
                        "client_id", s.getClientId(),
                        "client_name", names.getOrDefault(s.getClientId(), ""),
                        "held_on", s.getHeldOn(),
                        "age_days", ChronoUnit.DAYS.between(s.getHeldOn(), day)))
                .toList();
        return Map.of("items", items, "total", all.size());
    }
}
