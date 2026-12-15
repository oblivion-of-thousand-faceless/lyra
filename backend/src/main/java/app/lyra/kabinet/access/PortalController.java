package app.lyra.kabinet.access;

import app.lyra.kabinet.access.AccessDtos.PortalHomework;
import app.lyra.kabinet.appointment.AppointmentRepository;
import app.lyra.kabinet.appointment.ScheduleService;
import app.lyra.kabinet.billing.ProductFeedback;
import app.lyra.kabinet.billing.ProductFeedbackRepository;
import app.lyra.kabinet.mail.MailService;
import app.lyra.kabinet.person.PersonService;
import app.lyra.kabinet.checkin.Checkin;
import app.lyra.kabinet.checkin.CheckinController;
import app.lyra.kabinet.checkin.CheckinRepository;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.document.Document;
import app.lyra.kabinet.document.DocumentController;
import app.lyra.kabinet.document.DocumentRepository;
import app.lyra.kabinet.document.StorageService;
import app.lyra.kabinet.habit.Habit;
import app.lyra.kabinet.habit.HabitDtos.HabitOut;
import app.lyra.kabinet.habit.HabitRepository;
import app.lyra.kabinet.habit.HabitService;
import app.lyra.kabinet.homework.HomeworkRepository;
import app.lyra.kabinet.homework.HomeworkService;
import app.lyra.kabinet.journal.JournalController;
import app.lyra.kabinet.journal.JournalEntry;
import app.lyra.kabinet.journal.JournalRepository;
import app.lyra.kabinet.measure.MeasureDtos;
import app.lyra.kabinet.measure.MeasureRepository;
import app.lyra.kabinet.measure.MeasureService;
import app.lyra.kabinet.message.MessageService;
import app.lyra.kabinet.app.AppsService;
import app.lyra.kabinet.method.MethodService;
import app.lyra.kabinet.safety.SafetyPlanController;
import app.lyra.kabinet.safety.SafetyPlanRepository;
import app.lyra.kabinet.settings.SettingsService;
import app.lyra.kabinet.therapist.TherapistRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.util.*;

/**
 * The client portal: no therapist session, token only. What the client sees and does: homework, the
 * journal, mood, measures, appointments, files, the safety plan.
 * Never: notes, protocols, the intake form, payments — and never goals or habits: those belong to the
 * method app the client is connected to (Polaris Atlas), because a method is a separate application and
 * LYRA connects it instead of copying it (Taras, 2026-09-19). The only habits that reach the portal are
 * the ones a therapist's *own* method prescribes, and they live on that method's screen.
 * Everything the client does (apart from private journal entries) is visible to the therapist on the client card.
 */
@RestController
@RequestMapping("/api/portal")
@Transactional
public class PortalController {
    public record ToggleIn(String reflection) {}
    public record CheckinIn(@Min(1) @Max(5) int mood, String note, List<String> tags) {}
    public record CheckIn(String day) {}
    /** `seenStartsAt` is required: when it was optional the conflict check could be skipped by
     * leaving one key out of the request, which defeated the whole point of it. */
    public record ChangeIn(@NotBlank String kind, Instant proposedAt,
                           @jakarta.validation.constraints.NotNull Instant seenStartsAt, String note) {}
    public record FeedbackIn(@NotBlank String body, String page) {}
    /** Bounded like every other portal write: a pairing code is eight characters plus a dash. */
    public record MergeIn(@NotBlank @jakarta.validation.constraints.Size(max = 40) String code) {}
    /** 20 000 characters is about thirty pages of writing in one entry — generous, and finite. */
    public record JournalIn(String kind, @jakarta.validation.constraints.Size(max = 20_000) String text,
                            @Min(1) @Max(5) Integer mood, List<String> tags,
                            Map<String, Object> fields, Boolean privateEntry) {}

    private final AccessService access;
    private final ClientRepository clients;
    private final TherapistRepository therapists;
    private final HomeworkRepository homework;
    private final MeasureRepository measures;
    private final MeasureService measureService;
    private final CheckinRepository checkins;
    private final CheckinController checkinOut;
    private final AppointmentRepository appointments;
    private final DocumentRepository documents;
    private final StorageService storage;
    private final SettingsService settings;
    private final HabitRepository habits;
    private final HabitService habitService;
    private final JournalRepository journal;
    private final JournalController journalOut;
    private final SafetyPlanRepository safety;
    private final SafetyPlanController safetyOut;
    private final Json json;
    private final MethodService methods;
    private final MessageService messages;
    private final AppsService apps;
    private final app.lyra.kabinet.quote.QuoteService quotes;
    private final ScheduleService schedule;
    private final ProductFeedbackRepository feedback;
    private final MailService mail;
    private final PersonService persons;
    private final app.lyra.kabinet.config.AppProperties props;
    private final PortalThrottle throttle;

    public PortalController(AccessService access, ClientRepository clients, TherapistRepository therapists,
                            HomeworkRepository homework, MeasureRepository measures, MeasureService measureService,
                            CheckinRepository checkins, CheckinController checkinOut, AppointmentRepository appointments,
                            DocumentRepository documents, StorageService storage, SettingsService settings,
                            HabitRepository habits, HabitService habitService, JournalRepository journal,
                            JournalController journalOut, SafetyPlanRepository safety, SafetyPlanController safetyOut, Json json,
                            MethodService methods, MessageService messages, AppsService apps,
                            ScheduleService schedule, ProductFeedbackRepository feedback, MailService mail,
                            PersonService persons, app.lyra.kabinet.config.AppProperties props,
                            PortalThrottle throttle,
                            app.lyra.kabinet.quote.QuoteService quotes) {
        this.access = access;
        this.clients = clients;
        this.therapists = therapists;
        this.homework = homework;
        this.measures = measures;
        this.measureService = measureService;
        this.checkins = checkins;
        this.checkinOut = checkinOut;
        this.appointments = appointments;
        this.documents = documents;
        this.storage = storage;
        this.settings = settings;
        this.habits = habits;
        this.habitService = habitService;
        this.journal = journal;
        this.journalOut = journalOut;
        this.safety = safety;
        this.safetyOut = safetyOut;
        this.json = json;
        this.methods = methods;
        this.messages = messages;
        this.apps = apps;
        this.quotes = quotes;
        this.schedule = schedule;
        this.feedback = feedback;
        this.mail = mail;
        this.persons = persons;
        this.props = props;
        this.throttle = throttle;
    }

    private ClientAccess resolve(String token) {
        return access.resolve(token).orElseThrow(() -> ApiException.notFound("link"));
    }

    /**
     * Resolving the link and spending the hour's allowance are one step, because forgetting the second
     * is invisible: a review counted the ceilings and found that two of the sixteen paths had one. The
     * journal — a `text` column with no cap, written by a link that is the whole credential — was the
     * expensive one. Every path names its kind here; the few that still resolve first do it because
     * they count only once the row is known to exist, so a loop of 404s cannot spend a real client's
     * allowance and lock them out of cancelling their own session.
     */
    private ClientAccess resolve(String token, String kind) {
        var a = resolve(token);
        throttle.check(kind, a.getClientId());
        return a;
    }

    /**
     * The client's "today": the device's own date, but only where that is plausible.
     *
     * A person in Lisbon really is a day behind a practice in Auckland for part of the day, so the device
     * gets to say which day it is on. What it does not get to say is *any* day: the value was parsed and
     * used as-is, and `checkHabit` then bounds its target relative to it — so `?today=2019-01-01` wrote a
     * 2019-dated tick and `?today=2030-01-01` a future one, both of which render in the therapist's month
     * grid and count towards the adherence they read before a session. A magic link is the whole
     * credential here; a window of one day either side of the practice's date is the whole latitude a
     * time zone can justify.
     */
    private static LocalDate parseDay(String day) {
        try {
            return LocalDate.parse(day);
        } catch (DateTimeException e) {
            throw ApiException.unprocessable("day: YYYY-MM-DD");
        }
    }

    private LocalDate today(ClientAccess a, String day) {
        var t = therapists.findById(a.getTherapistId()).orElseThrow();
        LocalDate here = LocalDate.now(ZoneId.of(String.valueOf(settings.read(t).getOrDefault("timezone", "Europe/Kyiv"))));
        if (day == null || day.isBlank()) return here;
        LocalDate asked = parseDay(day);
        if (asked.isBefore(here.minusDays(1)) || asked.isAfter(here.plusDays(1))) {
            throw ApiException.unprocessable("day: out_of_range");
        }
        return asked;
    }

    private static PortalHomework hw(app.lyra.kabinet.homework.Homework h) {
        return new PortalHomework(h.getId(), h.getText(), h.getDueOn(), h.getDoneAt(), h.getReflection(), h.getCreatedBy());
    }

    /** What a client sees their therapist called: the portal name, the practice name, or the address. */
    private static String therapistName(String display, app.lyra.kabinet.therapist.Therapist t) {
        if (!display.isBlank()) return display;
        if (t.getName() != null && !t.getName().isBlank()) return t.getName();
        return app.lyra.kabinet.therapist.AuthController.nameFrom(t.getEmail());
    }

    @GetMapping("/{token}")
    Map<String, Object> portal(@PathVariable String token, @RequestParam(required = false) String today) {
        var a = resolve(token, "portal");
        var client = clients.findById(a.getClientId()).orElseThrow(() -> ApiException.notFound("link"));
        var therapist = therapists.findById(a.getTherapistId()).orElseThrow(() -> ApiException.notFound("link"));
        var prefs = settings.read(therapist);
        LocalDate day = today(a, today);
        String display = String.valueOf(prefs.getOrDefault("portal_display_name", ""));
        // the step of the day of an active method becomes homework exactly once — before we hand back the task list
        // a race with another request for the same portal means the other one already wrote it
        try { methods.materializeAll(client.getId(), day, therapist.getLang()); }
        catch (org.springframework.dao.DataIntegrityViolationException ignored) { /* already there */ }
        var out = new LinkedHashMap<String, Object>();
        out.put("client_id", client.getId());
        out.put("client_name", client.getName());
        out.put("messages_unread", messages.unreadFromTherapist(client.getId()));
        out.put("reply_hours", prefs.getOrDefault("work_start", "09:00") + "–" + prefs.getOrDefault("work_end", "19:00"));
        // and never an empty string: a blank name drew an avatar with a dot in it and a nameless row
        out.put("therapist_name", therapistName(display, therapist));
        out.put("lang", therapist.getLang());
        // The practice's zone, because every hour on this screen was planned in it. Without it the
        // portal fell back to the browser's — so a client in Warsaw read «12:30» for the meeting the
        // therapist in Kyiv had made at 13:30, and the therapist could not discover it: opening the
        // client's own link in their own browser inherited their zone from the cabinet's storage.
        out.put("zone", prefs.getOrDefault("timezone", "Europe/Kyiv"));
        out.put("today", day.toString());
        // homework that belongs to a programme an app runs stays with the app: the same day's work must
        // not appear both in the client's queue here and inside the app's own tab
        var appOwned = methods.homeworkOwnedByApps(client.getId());
        var hwAll = HomeworkService.ordered(homework.findAllByClientId(client.getId())).stream()
                .filter(h -> !appOwned.contains(h.getId())).toList();
        out.put("homework", hwAll.stream().map(PortalController::hw).toList());
        out.put("pending_measures", measures.findAllByClientIdAndFilledAtIsNullOrderByRequestedAtAsc(client.getId()).stream()
                .map(m -> Map.of("id", m.getId(), "instrument", m.getInstrument(), "requested_at", m.getRequestedAt())).toList());
        // what the client already filled in, with the score: their own trajectory is the one thing that
        // belongs on a progress screen by the evidence (measurement-based care), and it is theirs to see.
        // The risk flag never crosses — a flag is the therapist's cue to act, not a verdict to read alone.
        out.put("measures", measures.findAllByClientIdOrderByRequestedAtDesc(client.getId()).stream()
                .filter(m -> m.getFilledAt() != null && m.getScore() != null)
                .map(m -> Map.of("id", m.getId(), "instrument", m.getInstrument(), "score", m.getScore(),
                        "band", m.getBand() == null ? "" : m.getBand(), "filled_at", m.getFilledAt()))
                .toList());
        // 90 days, the same window the cabinet reads: at 60 a back-dated entry could be invisible to the
        // client and visible to the therapist, and the within-person comparison on the progress screen
        // needs 14 days against the previous two months — 74 days of history to be arithmetically true
        var checkinList = checkins.findAllByClientIdAndAtGreaterThanEqualOrderByAtAsc(client.getId(), Instant.now().minus(Duration.ofDays(90)));
        out.put("checkins", checkinList.stream().map(checkinOut::out).toList());
        out.put("appointments", appointments.upcomingForClient(client.getId(), Instant.now()).stream().limit(5)
                .map(x -> Map.of("id", x.getId(), "starts_at", x.getStartsAt(), "ends_at", x.getEndsAt(), "kind", x.getKind(), "location", x.getLocation())).toList());
        // the whole schedule, not one line: what is coming, what has been, what was paid for, and what
        // the client may still change by themselves before they have to ask
        out.put("schedule", schedule.forPortal(client.getId(), therapist, Instant.now()));
        out.put("documents", documents.findAllByClientIdAndSharedWithClientTrueOrderByUploadedAtDesc(client.getId()).stream()
                .map(d -> Map.of("id", d.getId(), "filename", d.getFilename(), "mime", d.getMime(), "size", d.getSize())).toList());
        // the methods the client is running: the marathon page in the portal is assembled from these
        // identifiers, and a method an app delivers is not among them — it is that app's
        var methodList = methods.forPortal(client.getId(), day, therapist.getLang());
        var shownRuns = methodList.stream().map(m -> ((Number) m.get("run_id")).longValue())
                .collect(java.util.stream.Collectors.toSet());
        // A habit reaches the portal only as part of a method the therapist wrote themselves; there is no
        // habit tracker here any more, and no goals at all — that is the method app's parish. And only as
        // part of a method the portal actually draws: a habit belonging to an app-delivered run is
        // referenced by no screen here, so nobody could see it or tick it — and its ticks still counted
        // towards «активні дні» on the client's own home screen, which is a number about a person
        // assembled partly from something they were never shown.
        var habitList = habits.findAllByClientIdOrderByCreatedAtAsc(client.getId()).stream()
                .filter(h -> h.getArchivedAt() == null && h.getMethodRunId() != null)
                .filter(h -> shownRuns.contains(h.getMethodRunId()))
                .map(h -> habitService.out(h, day)).toList();
        out.put("habits", habitList);
        var entries = journal.findAllByClientIdAndAtGreaterThanEqualOrderByAtDesc(client.getId(), Instant.now().minus(Duration.ofDays(90)));
        out.put("journal", entries.stream().map(journalOut::out).toList());
        out.put("safety_plan", safetyOut.out(client.getId(), safety.findByClientId(client.getId()).orElse(null)));
        out.put("methods", methodList);
        // the apps the therapist granted access to: the client opens them from their own portal
        out.put("apps", apps.forPortal(client.getId()));
        // the work is over: the portal keeps everything and moves its focus to what stays with the person
        out.put("closed", client.getClosedAt() == null ? null : Map.of(
                "at", client.getClosedAt(),
                "note", client.getClosingNote(),
                "plan", client.getClosingPlan()));

        // Active days, for the client's own presence strip. There is no streak here: a streak works on loss
        // aversion (Duolingo's own account of it), and in therapy a broken streak is the lapse-to-relapse
        // mechanism being treated, not a motivator. Removing it from the screen was not enough — a field
        // that still exists comes back (Taras, 2026-09-19).
        ZoneId zone = ZoneId.of(String.valueOf(prefs.getOrDefault("timezone", "Europe/Kyiv")));
        Set<LocalDate> active = new HashSet<>();
        checkinList.forEach(c -> active.add(c.getAt().atZone(zone).toLocalDate()));
        entries.forEach(e -> active.add(e.getAt().atZone(zone).toLocalDate()));
        hwAll.stream().filter(h -> h.getDoneAt() != null).forEach(h -> active.add(h.getDoneAt().atZone(zone).toLocalDate()));
        habitList.forEach(h -> active.addAll(h.checks()));
        long doneTasks = hwAll.stream().filter(h -> h.getDoneAt() != null).count();
        var stats = new LinkedHashMap<String, Object>();
        stats.put("active_days_30", active.stream().filter(d -> !d.isBefore(day.minusDays(29)) && !d.isAfter(day)).count());
        stats.put("tasks_done", doneTasks);
        stats.put("tasks_total", hwAll.size());
        stats.put("journal_count", entries.size());
        out.put("stats", stats);
        // The day's words. Chosen from what the person kept and waved away *before* today, so a tap
        // never moves the line under the finger that tapped it; and softened after a check-in at the
        // bottom of the scale, because a line that pushes is not what that day needs.
        boolean low = lowBefore(client.getId(), day, zone);
        out.put("quote", quotes.today(client.getId(), day, zone, low));
        return out;
    }

    // ---- homework, measures, check-ins ----

    /**
     * The client's own copy of everything they can see here — the right to it is theirs (GDPR 15 and 20),
     * and it is also what the end of the work needs: the record stays with the person, not only with us.
     */
    @GetMapping("/{token}/export")
    ResponseEntity<Map<String, Object>> export(@PathVariable String token, @RequestParam(required = false) String today) {
        var a = resolve(token, "read");
        var out = new LinkedHashMap<>(portal(token, today));
        // The screen shows ninety days because that is what a person reads; a copy of their record is not
        // a screen. The three windowed lists are replaced here with everything, private entries included —
        // those are the person's own words, and this is the one file that goes to them and to nobody else.
        out.put("journal", journal.findAllByClientIdAndAtGreaterThanEqualOrderByAtDesc(a.getClientId(), Instant.EPOCH)
                .stream().map(journalOut::out).toList());
        out.put("checkins", checkins.findAllByClientIdAndAtGreaterThanEqualOrderByAtAsc(a.getClientId(), Instant.EPOCH)
                .stream().map(checkinOut::out).toList());
        out.put("messages", messages.thread(a.getClientId(), "client", null, false));
        // what they kept and waved away of the day's words: theirs, and in nobody else's download
        out.put("quote_reactions", quotes.history(a.getClientId()));
        out.put("exported_at", Instant.now().toString());
        String name = "lyra-" + LocalDate.now() + ".json";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(out);
    }

    public record TaskIn(String text, LocalDate due_on) {}

    /**
     * A task of the client's own, on a day of their choosing. Bounded like any portal write; the text
     * is bounded too, because a task is a line, not a page. Nothing here reaches the therapist's plans
     * — it is the person's own list, shown to the therapist the way their journal is.
     */
    @PostMapping("/{token}/homework")
    PortalHomework addTask(@PathVariable String token, @RequestBody TaskIn in) {
        var a = resolve(token, "write");
        String text = in == null || in.text() == null ? "" : in.text().strip();
        if (text.isEmpty() || text.length() > 400) throw ApiException.unprocessable("text");
        if (in.due_on() != null && (in.due_on().isBefore(LocalDate.now().minusYears(1)) || in.due_on().isAfter(LocalDate.now().plusYears(1)))) throw ApiException.unprocessable("due_on");
        var h = new app.lyra.kabinet.homework.Homework();
        h.setTherapistId(a.getTherapistId()); h.setClientId(a.getClientId());
        h.setText(text); h.setDueOn(in.due_on()); h.setCreatedBy("client");
        return hw(homework.save(h));
    }

    @PatchMapping("/{token}/homework/{id}")
    PortalHomework editTask(@PathVariable String token, @PathVariable Long id, @RequestBody TaskIn in) {
        var a = resolve(token, "write");
        var h = homework.findByIdAndClientId(id, a.getClientId()).orElseThrow(() -> ApiException.notFound("task"));
        // a therapist's task is the therapist's word: the client does it or leaves it, but does not rewrite it
        if (!"client".equals(h.getCreatedBy())) throw ApiException.notFound("task");
        if (in != null && in.text() != null) {
            String text = in.text().strip();
            if (text.isEmpty() || text.length() > 400) throw ApiException.unprocessable("text");
            h.setText(text);
        }
        if (in != null) h.setDueOn(in.due_on());
        return hw(homework.save(h));
    }

    @DeleteMapping("/{token}/homework/{id}")
    org.springframework.http.ResponseEntity<Void> deleteTask(@PathVariable String token, @PathVariable Long id) {
        var a = resolve(token, "erase");
        var h = homework.findByIdAndClientId(id, a.getClientId()).orElseThrow(() -> ApiException.notFound("task"));
        if (!"client".equals(h.getCreatedBy())) throw ApiException.notFound("task");
        homework.delete(h);
        return org.springframework.http.ResponseEntity.noContent().build();
    }

    @PostMapping("/{token}/homework/{id}/toggle")
    PortalHomework toggle(@PathVariable String token, @PathVariable Long id, @RequestBody(required = false) ToggleIn in) {
        var a = resolve(token, "write");
        var h = homework.findByIdAndClientId(id, a.getClientId()).orElseThrow(() -> ApiException.notFound("task"));
        h.toggle("client");
        if (h.getDoneAt() != null && in != null && in.reflection() != null && !in.reflection().isBlank()) {
            h.setReflection(in.reflection().strip());
            h.setReflectedAt(Instant.now());
        }
        return hw(homework.save(h));
    }

    @PostMapping("/{token}/measures/{id}")
    MeasureDtos.MeasureOut fillMeasure(@PathVariable String token, @PathVariable Long id, @Valid @RequestBody MeasureDtos.AnswersIn in) {
        var a = resolve(token, "write");
        var m = measures.findByIdAndClientId(id, a.getClientId()).orElseThrow(() -> ApiException.notFound("measure"));
        if (!m.isPending()) throw new ApiException(HttpStatus.CONFLICT, "already filled");
        return measureService.out(measureService.fill(m, in.answers(), "client"));
    }

    @PostMapping("/{token}/checkins")
    @ResponseStatus(HttpStatus.CREATED)
    CheckinController.CheckinOut checkin(@PathVariable String token, @Valid @RequestBody CheckinIn in) {
        var a = resolve(token, "write");
        var c = new Checkin();
        c.setTherapistId(a.getTherapistId());
        c.setClientId(a.getClientId());
        c.setMood(in.mood());
        c.setNote(in.note() == null ? "" : in.note().strip());
        c.setTags(json.write(cleanTags(in.tags())));
        var saved = checkins.save(c);
        // The mood of a day is this product's fact, and the companion app's projection is built partly
        // on it — so it travels, once, after the row exists. On a thread of its own: a person tapping a
        // number must not wait for another process, and must not lose the check-in if it is down.
        sendMoodOf(a, today(a, null));
        return checkinOut.out(saved);
    }

    /**
     * What the connected apps are told about a day, computed rather than taken from the last tap.
     *
     * A day can hold several check-ins and any of them can be taken back — and «Повернути» is not
     * decoration here, it is eight seconds the product promises on purpose. Sending the number that
     * was just typed left the app holding a feeling somebody had already withdrawn, with no way to
     * find out. So the day is recomputed from what is left of it, and an empty day sends `null`.
     */
    private void sendMoodOf(ClientAccess a, LocalDate day) {
        ZoneId zone = ZoneId.of(String.valueOf(settings.read(
                therapists.findById(a.getTherapistId()).orElseThrow()).getOrDefault("timezone", "Europe/Kyiv")));
        var onThatDay = checkins.findAllByClientIdAndAtGreaterThanEqualOrderByAtAsc(
                        a.getClientId(), day.minusDays(2).atStartOfDay(zone).toInstant()).stream()
                .filter(c -> c.getAt().atZone(zone).toLocalDate().equals(day))
                .map(Checkin::getMood)
                .toList();
        Integer mood = onThatDay.isEmpty() ? null
                : (int) Math.round(onThatDay.stream().mapToInt(Integer::intValue).average().orElse(0));
        apps.laterPushMood(a.getClientId(), day, mood);
    }

    /**
     * The person's latest check-in before today was at the bottom of the scale. One function and one
     * window, because two callers each computing it their own way — ninety days on the read, thirty on
     * the write — showed a soft line and then, on the tap that kept it, a different one.
     */
    private boolean lowBefore(Long clientId, LocalDate day, ZoneId zone) {
        Instant dawn = day.atStartOfDay(zone).toInstant();
        return checkins.findAllByClientIdAndAtGreaterThanEqualOrderByAtAsc(clientId, day.minusDays(90).atStartOfDay(zone).toInstant())
                .stream().filter(c -> c.getAt().isBefore(dawn)).reduce((x, y) -> y).map(c -> c.getMood() <= 2).orElse(false);
    }

    public record QuoteReactionIn(String reaction) {}

    /**
     * What the person thought of a line: "like", "dislike", or nothing to take it back.
     *
     * Answers with the line the day now shows, because waving today's away brings one other — once.
     */
    @PutMapping("/{token}/quotes/{code}/reaction")
    app.lyra.kabinet.quote.QuoteService.QuoteOut reactToQuote(@PathVariable String token, @PathVariable String code,
                                                             @RequestParam(required = false) String today,
                                                             @RequestBody QuoteReactionIn in) {
        var a = resolve(token, "quote");
        if (!code.matches("[a-z][0-9]{3}")) throw ApiException.notFound("quote");
        quotes.react(a.getTherapistId(), a.getClientId(), code, in == null ? null : in.reaction());
        var t = therapists.findById(a.getTherapistId()).orElseThrow();
        ZoneId zone = ZoneId.of(String.valueOf(settings.read(t).getOrDefault("timezone", "Europe/Kyiv")));
        // the same day the read used, decided the same way: near midnight the two used to disagree, and
        // keeping a line answered with tomorrow's
        LocalDate day = today(a, today);
        boolean low = lowBefore(a.getClientId(), day, zone);
        return quotes.today(a.getClientId(), day, zone, low);
    }

    /** The lines this person kept — their own shelf. */
    @GetMapping("/{token}/quotes/kept")
    java.util.List<app.lyra.kabinet.quote.QuoteService.QuoteOut> keptQuotes(@PathVariable String token) {
        var a = resolve(token, "read");
        return quotes.kept(a.getClientId());
    }

    /**
     * Taking a check-in back. A tap that cannot be undone teaches a person to under-report rather than
     * to correct themselves — concealment in therapy runs on shame, not on forgetfulness (Farber 2020).
     * Note what this does *not* promise: the therapist's feed and the attention rules are push, so a row
     * may already have been seen. Deleting removes it from the record, not from someone's memory.
     */
    @DeleteMapping("/{token}/checkins/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCheckin(@PathVariable String token, @PathVariable Long id) {
        var a = resolve(token);
        var c = checkins.findByIdAndClientId(id, a.getClientId()).orElseThrow(() -> ApiException.notFound("checkin"));
        // counted after the row is found, not before: otherwise a loop of 404s spends the real
        // client's allowance and locks them out of cancelling their own session
        throttle.check("erase", a.getClientId());
        ZoneId zone = ZoneId.of(String.valueOf(settings.read(
                therapists.findById(a.getTherapistId()).orElseThrow()).getOrDefault("timezone", "Europe/Kyiv")));
        LocalDate day = c.getAt().atZone(zone).toLocalDate();
        checkins.delete(c);
        checkins.flush();
        // and the app is told, because «Повернути» that only works on one of two screens is not a way back
        sendMoodOf(a, day);
    }

    private static List<String> cleanTags(List<String> tags) {
        if (tags == null) return List.of();
        return tags.stream().filter(Objects::nonNull).map(String::strip).filter(s -> !s.isEmpty()).distinct().limit(20).toList();
    }

    // ---- habits of a method ----

    private Habit ownHabit(ClientAccess a, Long id) {
        return habits.findByIdAndClientId(id, a.getClientId()).orElseThrow(() -> ApiException.notFound("habit"));
    }

    /** A tap on a day: tick it or untick it. Allowed for today and up to 7 days back (forgetting to tick is not a problem). */
    @PostMapping("/{token}/habits/{id}/check")
    HabitOut checkHabit(@PathVariable String token, @PathVariable Long id, @RequestBody(required = false) CheckIn in, @RequestParam(required = false) String today) {
        var a = resolve(token, "write");
        var h = ownHabit(a, id);
        LocalDate day = today(a, today);
        // the body's `day` is the day being ticked, not a claim about what today is: it has its own rule
        // (this week, never ahead), checked below against a `day` that is now itself bounded
        LocalDate target = in == null || in.day() == null ? day : parseDay(in.day());
        if (target.isAfter(day) || target.isBefore(day.minusDays(7))) throw ApiException.unprocessable("day: only today or last 7 days");
        habitService.toggle(h, target);
        return habitService.out(h, day);
    }

    // ---- the schedule ----

    /**
     * Moving or cancelling a meeting. Inside the practice's window this *is* the change; outside it the
     * same request becomes a question for the therapist. The client never has to know which of the two
     * happened in advance — the answer says.
     */
    @PostMapping("/{token}/appointments/{id}/change")
    Map<String, Object> change(@PathVariable String token, @PathVariable Long id, @Valid @RequestBody ChangeIn in) {
        var a = resolve(token);
        var appointment = appointments.findById(id).filter(x -> x.getClientId().equals(a.getClientId()))
                .orElseThrow(() -> ApiException.notFound("appointment"));
        throttle.check("write", a.getClientId());
        var therapist = therapists.findById(a.getTherapistId()).orElseThrow();
        boolean closed = clients.findById(a.getClientId()).map(c -> c.getClosedAt() != null).orElse(true);
        return schedule.clientChange(appointment, therapist, closed, in.kind(), in.proposedAt(), in.seenStartsAt(),
                in.note(), Instant.now());
    }

    // ---- one person, several therapists ----

    /**
     * Who else this person works with. Names and counts only: the server never hands one card's
     * contents — or one card's link — to another. A browser that has both links opens both.
     */
    @GetMapping("/{token}/people")
    Map<String, Object> people(@PathVariable String token) {
        var a = resolve(token, "portal");
        var client = clients.findById(a.getClientId()).orElseThrow();
        var therapist = therapists.findById(a.getTherapistId()).orElseThrow();
        String display = String.valueOf(settings.read(therapist).getOrDefault("portal_display_name", ""));
        return Map.of(
                "me", Map.of("client_id", client.getId(), "therapist", therapistName(display, therapist)),
                "linked", persons.personOf(client.getId()) != null,
                "others", persons.siblings(client.getId()));
    }

    /** A code to type into another card of the same person. Ten minutes, one use. */
    @PostMapping("/{token}/people/code")
    Map<String, Object> mergeCode(@PathVariable String token, jakarta.servlet.http.HttpServletRequest http) {
        var a = resolve(token);
        throttle.check("code", a.getClientId(), http.getRemoteAddr());
        return persons.newCode(a.getClientId());
    }

    /** Joining this card to the one that produced the code. Both sessions have to be open to do it. */
    @PostMapping("/{token}/people/merge")
    Map<String, Object> merge(@PathVariable String token, @Valid @RequestBody MergeIn in,
                              jakarta.servlet.http.HttpServletRequest http) {
        var a = resolve(token);
        // guessing somebody else's pairing code is the one thing here worth brute-forcing, and a card
        // id is free to mint — so the address counts against the same ceiling
        throttle.check("merge", a.getClientId(), http.getRemoteAddr());
        return persons.merge(a.getClientId(), in.code());
    }

    /** Letting go of one card without touching the others. */
    @DeleteMapping("/{token}/people/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlink(@PathVariable String token) {
        var a = resolve(token, "write");
        persons.unlink(a.getClientId());
    }

    /**
     * Hours the therapist has free. Times only — never who or what fills the rest of the day. Without
     * them a client proposing a new time is guessing, and the therapist ends up answering by hand.
     */
    @GetMapping("/{token}/slots")
    List<Instant> slots(@PathVariable String token) {
        // a free-hours list is a live occupancy map of somebody's week: it is not for polling, and
        // when the work is over it is not the client's to hold either — `change` refuses them, so
        // handing them the calendar behind it was the same secret with one step removed
        var a = resolve(token, "read");
        if (clients.findById(a.getClientId()).map(c -> c.getClosedAt() != null).orElse(true)) return List.of();
        var therapist = therapists.findById(a.getTherapistId()).orElseThrow();
        return schedule.freeSlots(therapist, a.getClientId(), 21, Instant.now());
    }

    /** Taking an ask back. A request that cannot be withdrawn makes people write a message instead. */
    @DeleteMapping("/{token}/appointments/requests/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void withdraw(@PathVariable String token, @PathVariable Long id) {
        var a = resolve(token, "write");
        schedule.withdraw(id, a.getClientId());
    }

    // ---- telling us something is wrong ----

    /**
     * A word to the people who build this. Deliberately not a message to the therapist: a complaint
     * about a button has no business arriving in a therapy conversation, and the person writing it
     * should not have to weigh whether it will be read as something about them.
     */
    @PostMapping("/{token}/feedback")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> feedback(@PathVariable String token, @Valid @RequestBody FeedbackIn in) {
        var a = resolve(token);
        throttle.check("feedback", a.getClientId());
        String body = in.body().strip();
        if (body.length() > 4000) body = body.substring(0, 4000);
        var row = new ProductFeedback();
        row.setTherapistId(a.getTherapistId());
        row.setClientId(a.getClientId());
        row.setBody(body);
        row.setPage(in.page() == null ? "" : in.page().strip());
        feedback.save(row);
        // and it leaves the building when there is somewhere for it to go. Addressed to us, never to
        // the therapist: their outbox is for their own practice, and a complaint about a button in
        // there would be both useless and a small betrayal of what the person was told.
        String to = props.feedbackEmail();
        if (to != null && !to.isBlank()) mail.enqueue(a.getTherapistId(), to, "Portal feedback", body, "feedback");
        return Map.of("ok", true);
    }

    // ---- journal ----

    @PostMapping("/{token}/journal")
    @ResponseStatus(HttpStatus.CREATED)
    JournalController.EntryOut addEntry(@PathVariable String token, @Valid @RequestBody JournalIn in) {
        var a = resolve(token, "write");
        String kind = in.kind() == null ? "journal" : in.kind();
        if (!kind.matches("journal|thought|gratitude")) throw ApiException.unprocessable("kind: journal | thought | gratitude");
        String text = in.text() == null ? "" : in.text().strip();
        Map<String, Object> fields = in.fields() == null ? null : new LinkedHashMap<>(in.fields());
        if (text.isEmpty() && (fields == null || fields.values().stream().allMatch(v -> v == null || String.valueOf(v).isBlank()))) {
            throw ApiException.unprocessable("entry is empty");
        }
        var e = new JournalEntry();
        e.setTherapistId(a.getTherapistId());
        e.setClientId(a.getClientId());
        e.setKind(kind);
        e.setText(text);
        e.setMood(in.mood());
        e.setTags(json.write(cleanTags(in.tags())));
        e.setFields(fields == null ? null : json.write(fields));
        e.setPrivateEntry(Boolean.TRUE.equals(in.privateEntry()));
        return journalOut.out(journal.save(e));
    }

    @PatchMapping("/{token}/journal/{id}")
    JournalController.EntryOut patchEntry(@PathVariable String token, @PathVariable Long id, @RequestBody Map<String, Object> body) {
        var a = resolve(token, "write");
        var e = journal.findByIdAndClientId(id, a.getClientId()).orElseThrow(() -> ApiException.notFound("entry"));
        if (body.containsKey("private")) e.setPrivateEntry(Boolean.TRUE.equals(body.get("private")));
        if (body.containsKey("text")) {
            String text = body.get("text") == null ? "" : String.valueOf(body.get("text")).strip();
            if (text.length() > 20_000) throw ApiException.unprocessable("text: too long");
            e.setText(text);
        }
        return journalOut.out(journal.save(e));
    }

    @DeleteMapping("/{token}/journal/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteEntry(@PathVariable String token, @PathVariable Long id) {
        var a = resolve(token);
        var e = journal.findByIdAndClientId(id, a.getClientId()).orElseThrow(() -> ApiException.notFound("entry"));
        throttle.check("erase", a.getClientId());
        journal.delete(e);
    }

    @GetMapping("/{token}/documents/{id}")
    ResponseEntity<Resource> document(@PathVariable String token, @PathVariable Long id) {
        var a = resolve(token, "read");
        Document d = documents.findByIdAndClientIdAndSharedWithClientTrue(id, a.getClientId()).orElseThrow(() -> ApiException.notFound("file"));
        return DocumentController.download(storage, d);
    }
}
