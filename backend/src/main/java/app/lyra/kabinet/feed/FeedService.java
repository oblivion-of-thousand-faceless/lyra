package app.lyra.kabinet.feed;

import app.lyra.kabinet.appointment.Appointment;
import app.lyra.kabinet.appointment.AppointmentRepository;
import app.lyra.kabinet.checkin.Checkin;
import app.lyra.kabinet.checkin.CheckinRepository;
import app.lyra.kabinet.client.Client;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.dashboard.AttentionService;
import app.lyra.kabinet.habit.HabitRepository;
import app.lyra.kabinet.homework.Homework;
import app.lyra.kabinet.homework.HomeworkRepository;
import app.lyra.kabinet.journal.JournalController;
import app.lyra.kabinet.journal.JournalEntry;
import app.lyra.kabinet.journal.JournalRepository;
import app.lyra.kabinet.measure.Measure;
import app.lyra.kabinet.measure.MeasureRepository;
import app.lyra.kabinet.note.Note;
import app.lyra.kabinet.note.NoteRepository;
import app.lyra.kabinet.session.NoteTemplates;
import app.lyra.kabinet.session.SessionRepository;
import app.lyra.kabinet.session.SessionService;
import app.lyra.kabinet.session.TherapySession;
import app.lyra.kabinet.settings.SettingsService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The feed of the day: professional news (shared by everyone) and one tab per client.
 * A client's tab has three layers, from the alarming to the everyday: what is worrying,
 * what is new since the last session, what is needed before the session.
 *
 * There is no lookup by client name here: "news about a client" means only
 * the events in their region and whatever they left in the portal themselves.
 * Everything is computed with aggregates over the whole list; there are no per-client queries.
 */
@Service
public class FeedService {
    private final ClientRepository clients;
    private final NewsItemRepository news;
    private final AttentionService attention;
    private final SessionRepository sessions;
    private final SessionService sessionService;
    private final AppointmentRepository appointments;
    private final HomeworkRepository homework;
    private final JournalRepository journal;
    private final JournalController journalOut;
    private final CheckinRepository checkins;
    private final HabitRepository habits;
    private final MeasureRepository measures;
    private final NoteRepository notes;
    private final SettingsService settings;
    private final CurrentTherapist current;
    private final Json json;

    public FeedService(ClientRepository clients, NewsItemRepository news, AttentionService attention,
                          SessionRepository sessions, SessionService sessionService, AppointmentRepository appointments,
                          HomeworkRepository homework, JournalRepository journal, JournalController journalOut,
                          CheckinRepository checkins, HabitRepository habits, MeasureRepository measures,
                          NoteRepository notes, SettingsService settings, CurrentTherapist current, Json json) {
        this.clients = clients;
        this.news = news;
        this.attention = attention;
        this.sessions = sessions;
        this.sessionService = sessionService;
        this.appointments = appointments;
        this.homework = homework;
        this.journal = journal;
        this.journalOut = journalOut;
        this.checkins = checkins;
        this.habits = habits;
        this.measures = measures;
        this.notes = notes;
        this.settings = settings;
        this.current = current;
        this.json = json;
    }

    /** Professional news from the latest picks. */
    public List<Map<String, Object>> news() {
        return news.findTop12ByPickedOnIsNotNullOrderByPickedOnDescScoreDesc().stream()
                .map(n -> Map.<String, Object>of("id", n.getId(), "title", n.getTitle(),
                        "summary_uk", n.getSummaryUk(), "summary_en", n.getSummaryEn(),
                        "url", n.getUrl(), "source", n.getSource(), "published_at", n.getPublishedAt())).toList();
    }

    /**
     * A client's tab: the same shape both for the feed and for "next session" on the day screen.
     * The already-loaded list of clients comes in as an argument, so preparing for a single session
     * does not drag in extra queries across the whole practice.
     */
    public List<Map<String, Object>> rows(Long tid, List<Client> active, Map<String, Object> prefs,
                                          LocalDate day, ZoneId zone) {
        if (active.isEmpty()) return List.of();
        Instant now = Instant.now();
        List<Long> ids = active.stream().map(Client::getId).toList();
        var reasons = attention.forClients(active, prefs, day, zone);

        // each client's last session: the cut-off for "what is new" and the source of the plan
        Map<Long, TherapySession> lastSession = new HashMap<>();
        sessions.lastByClient(ids).forEach(s -> lastSession.put(s.getClientId(), s));

        // Scoped to the clients asked about, not to the practice. The doc above has always said that
        // preparing for one session does not drag in the whole practice — but every query here was
        // keyed on the therapist, so opening a single card read sixty days of homework, journal,
        // check-ins and measures for everybody, and every memo ever written with no time bound at all.
        Instant window = now.minus(Duration.ofDays(60));
        Map<Long, List<Homework>> hw = homework.openOrDoneSinceFor(ids, window).stream()
                .collect(Collectors.groupingBy(Homework::getClientId));
        Map<Long, List<JournalEntry>> jr = journal.findAllByClientIdInAndPrivateEntryFalseAndAtGreaterThanEqualOrderByAtDesc(ids, window).stream()
                .collect(Collectors.groupingBy(JournalEntry::getClientId));
        Map<Long, List<Checkin>> ch = checkins.findAllByClientIdInAndAtGreaterThanEqualOrderByAtDesc(ids, window).stream()
                .collect(Collectors.groupingBy(Checkin::getClientId));
        Map<Long, List<Measure>> ms = measures.filledSinceFor(ids, window).stream()
                .collect(Collectors.groupingBy(Measure::getClientId));
        Map<Long, List<Note>> memos = notes.findAllByClientIdInAndKindAndCapturedAtGreaterThanEqualOrderByCapturedAtDescIdDesc(ids, "memo", window).stream()
                .collect(Collectors.groupingBy(Note::getClientId));
        Map<Long, Integer> habitRate = new HashMap<>();
        habits.rate30ByClient(ids).forEach(r -> {
            double done = ((Number) r[1]).doubleValue(), expected = ((Number) r[2]).doubleValue();
            habitRate.put(((Number) r[0]).longValue(), expected < 1 ? 0 : (int) Math.min(100, Math.round(done * 100 / expected)));
        });
        Instant from = day.atStartOfDay(zone).toInstant(), to = day.plusDays(1).atStartOfDay(zone).toInstant();
        Set<Long> today = appointments.findAllByTherapistIdAndStartsAtBetweenOrderByStartsAt(tid, from, to).stream()
                .map(Appointment::getClientId).collect(Collectors.toSet());
        Map<Long, Instant> next = new HashMap<>();
        appointments.nextPlannedByClient(ids, now).forEach(r -> next.put((Long) r[0], (Instant) r[1]));

        var rows = new ArrayList<Map<String, Object>>();
        for (Client c : active) {
            var since = boundary(lastSession.get(c.getId()), zone, window);
            var doneHw = hw.getOrDefault(c.getId(), List.of()).stream()
                    .filter(h -> h.getDoneAt() != null && h.getDoneAt().isAfter(since)).toList();
            // the overdue items are the ones worth asking about at the start of the appointment
            var overdueHw = hw.getOrDefault(c.getId(), List.of()).stream()
                    .filter(h -> h.getDoneAt() == null && h.getDueOn() != null && h.getDueOn().isBefore(day)).toList();
            var entries = jr.getOrDefault(c.getId(), List.of()).stream().filter(e -> e.getAt().isAfter(since)).toList();
            var moods = ch.getOrDefault(c.getId(), List.of()).stream().filter(x -> x.getAt().isAfter(since)).toList();
            var clientReasons = reasons.getOrDefault(c.getId(), List.of());
            boolean hasNew = !doneHw.isEmpty() || !entries.isEmpty() || !moods.isEmpty();

            var row = new LinkedHashMap<String, Object>();
            row.put("client_id", c.getId());
            row.put("name", c.getName());
            row.put("flag", !clientReasons.isEmpty());
            row.put("has_new", hasNew);
            row.put("session_today", today.contains(c.getId()));
            row.put("next_appointment_at", next.get(c.getId()));
            row.put("reasons", clientReasons.stream().map(r -> Map.of("code", r.code(), "detail", r.detail(), "hint", r.hint())).toList());
            // Map.of rejects null, and "there has been no mood yet" is a legitimate state
            var moodSummary = new LinkedHashMap<String, Object>();
            moodSummary.put("count", moods.size());
            moodSummary.put("avg", moods.isEmpty() ? 0
                    : Math.round(moods.stream().mapToInt(Checkin::getMood).average().orElse(0) * 10) / 10.0);
            moodSummary.put("last_mood", moods.isEmpty() ? null : moods.getFirst().getMood());
            var sinceLast = new LinkedHashMap<String, Object>();
            sinceLast.put("homework", doneHw.stream().map(h -> Map.of("id", h.getId(), "text", h.getText(),
                    "reflection", h.getReflection() == null ? "" : h.getReflection())).toList());
            sinceLast.put("journal", entries.stream().limit(5).map(journalOut::out).toList());
            sinceLast.put("checkins", moodSummary);
            sinceLast.put("habits_rate", habitRate.getOrDefault(c.getId(), 0));
            row.put("since_last_session", sinceLast);
            row.put("before_session", beforeSession(c, lastSession.get(c.getId()), memos, ms, overdueHw));
            rows.add(row);
        }
        // first the ones that need a look, then the ones with something new, then today's sessions
        rows.sort(Comparator
                .comparing((Map<String, Object> r) -> !(Boolean) r.get("flag"))
                .thenComparing(r -> !(Boolean) r.get("has_new"))
                .thenComparing(r -> !(Boolean) r.get("session_today"))
                .thenComparing(r -> String.valueOf(r.get("name"))));
        return rows;
    }

    /**
     * The "since the last session" cut-off. The start of the day is too coarse: homework done
     * in the morning before the appointment has already been discussed there. So we take the moment of
     * the session itself — the timer, if it was ever started, otherwise the note's creation time.
     * For a note written later than the day of the session (backdated), the cut-off becomes the end of that day.
     */
    static Instant boundary(TherapySession last, ZoneId zone, Instant fallback) {
        if (last == null) return fallback;
        Instant dayStart = last.getHeldOn().atStartOfDay(zone).toInstant();
        Instant dayEnd = last.getHeldOn().plusDays(1).atStartOfDay(zone).toInstant();
        Instant moment = last.getStartedAt() != null ? last.getStartedAt() : last.getCreatedAt();
        return moment != null && moment.isAfter(dayStart) && moment.isBefore(dayEnd) ? moment : dayEnd;
    }

    /** What you need to know before the session: the plan from the last note, the memos, the latest measures. */
    private Map<String, Object> beforeSession(Client c, TherapySession last, Map<Long, List<Note>> memos,
                                              Map<Long, List<Measure>> ms, List<Homework> overdue) {
        var m = new LinkedHashMap<String, Object>();
        if (last != null) {
            var protocol = sessionService.readProtocol(last.getTemplate(), last.getProtocol());
            String plan = protocol == null ? "" : String.valueOf(protocol.getOrDefault(NoteTemplates.planKey(last.getTemplate()), ""));
            m.put("last_plan", plan.isBlank() ? null
                    : Map.of("session_id", last.getId(), "held_on", last.getHeldOn(), "text", plan));
        } else {
            m.put("last_plan", null);
        }
        m.put("homework_overdue", overdue.stream().limit(5)
                .map(h -> Map.of("id", h.getId(), "text", h.getText(), "due_on", h.getDueOn())).toList());
        m.put("memos", memos.getOrDefault(c.getId(), List.of()).stream().limit(5)
                .map(n -> Map.of("id", n.getId(), "text", n.getText(), "captured_at", n.getCapturedAt())).toList());
        m.put("measures", ms.getOrDefault(c.getId(), List.of()).stream()
                .sorted(Comparator.comparing(Measure::getFilledAt).reversed()).limit(3)
                .map(x -> Map.of("instrument", x.getInstrument(), "score", x.getScore(),
                        "band", x.getBand(), "filled_at", x.getFilledAt())).toList());
        return m;
    }
}
