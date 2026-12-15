package app.lyra.kabinet.method;

import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.habit.Habit;
import app.lyra.kabinet.habit.HabitRepository;
import app.lyra.kabinet.homework.Homework;
import app.lyra.kabinet.homework.HomeworkRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Methods: access, assignment, materialisation of the steps. The step of the day becomes a homework item,
 * and a method's habits are created at the start — so the portal and the client card see the familiar things, not the method.
 */
@Service
@Transactional
public class MethodService {
    public record MethodOut(Long id, String code, String kind, String title, String summary, int days, int priceCents,
                            String currency, String author, String access, long runs, boolean mine, Long copiedFrom,
                            String appCode, String appName,
                            List<Map<String, Object>> steps, List<Map<String, Object>> habits) {}
    public record RunOut(Long id, Long clientId, Long methodId, String methodTitle, String kind, LocalDate startedOn, String status,
                         int day, int days, int stepsDone, int stepsTotal, LocalDate finishedOn) {}

    private final app.lyra.kabinet.app.AppsService apps;
    private final MethodRepository methods;
    private final MethodLicenseRepository licenses;
    private final MethodRunRepository runs;
    private final MethodRunStepRepository steps;
    private final HomeworkRepository homework;
    private final HabitRepository habits;
    private final Json json;

    public MethodService(app.lyra.kabinet.app.AppsService apps, MethodRepository methods, MethodLicenseRepository licenses, MethodRunRepository runs,
                         MethodRunStepRepository steps, HomeworkRepository homework, HabitRepository habits, Json json) {
        this.apps = apps;
        this.methods = methods; this.licenses = licenses; this.runs = runs; this.steps = steps;
        this.homework = homework; this.habits = habits; this.json = json;
    }

    /**
     * May this therapist connect the app that delivers a paid method?
     *
     * The catalogue prices «Кайдзен-марафон» at 490 грн as a licence for the *method* — and that
     * method is marked as delivered by an app, which LYRA therefore refuses to run. So the therapist
     * was buying a licence for content this product will not deliver, while the app that does deliver
     * it could be connected for nothing. One of the two had to mean something: a licence keys on
     * (therapist, method), and for an app-delivered method that licence is what opens the app.
     *
     * An app no paid method names is free to connect, which is most of them.
     */
    public boolean mayConnect(Long therapistId, String appCode) {
        return methods.findAllByAppCodeAndTherapistIdIsNull(appCode).stream()
                .filter(m -> m.getPriceCents() > 0)
                .allMatch(m -> "granted".equals(access(m, therapistId)));
    }

    /** none — it is paid and there is no access; requested — access has been requested; granted — it can be assigned. */
    public String access(Method m, Long therapistId) {
        // your own method is always yours; a free catalogue one is open to everybody
        if (therapistId.equals(m.getTherapistId())) return "granted";
        if (m.getPriceCents() == 0) return "granted";
        return licenses.findByTherapistIdAndMethodId(therapistId, m.getId()).map(MethodLicense::getStatus).orElse("none");
    }

    public List<MethodOut> catalogue(Long therapistId, String lang) {
        return methods.visibleTo(therapistId).stream().map(m -> out(m, therapistId, lang)).toList();
    }

    /** Everything this therapist may see, as entities — for search, which needs the text, not a DTO. */
    public List<Method> visibleAll(Long therapistId) {
        return methods.visibleTo(therapistId);
    }

    public static String title(Method m, String lang) { return "en".equals(lang) ? m.getTitleEn() : m.getTitleUk(); }
    public static String summary(Method m, String lang) { return "en".equals(lang) ? m.getSummaryEn() : m.getSummaryUk(); }

    /** A method this therapist is allowed to see: their own, or a published catalogue one. */
    public Method visible(Long therapistId, Long id) {
        var m = methods.findById(id).orElseThrow(() -> ApiException.notFound("method"));
        boolean mine = therapistId.equals(m.getTherapistId());
        if (!mine && (m.getTherapistId() != null || !m.isPublished())) throw ApiException.notFound("method");
        return m;
    }

    /** A method this therapist is allowed to change: only their own. */
    public Method owned(Long therapistId, Long id) {
        return methods.findByIdAndTherapistId(id, therapistId).orElseThrow(() -> ApiException.notFound("method"));
    }

    public MethodOut out(Method m, Long therapistId, String lang) {
        boolean uk = !"en".equals(lang);
        var content = json.read(m.getContent(), Json.MAP, Map.of());
        @SuppressWarnings("unchecked")
        var rawSteps = (List<Map<String, Object>>) content.getOrDefault("steps", List.of());
        List<Map<String, Object>> stepsOut = rawSteps.stream().map(s -> Map.<String, Object>of(
                "day", s.get("day"), "kind", s.get("kind"),
                "title", str(s, uk ? "title_uk" : "title_en"), "text", str(s, uk ? "text_uk" : "text_en"))).toList();
        @SuppressWarnings("unchecked")
        var rawHabits = (List<Map<String, Object>>) content.getOrDefault("habits", List.of());
        List<Map<String, Object>> habitsOut = rawHabits.stream().map(h -> Map.<String, Object>of(
                "title", str(h, uk ? "title_uk" : "title_en"), "icon", str(h, "icon"),
                "days_per_week", h.getOrDefault("days_per_week", 7))).toList();
        // The curriculum is what is being sold. A paid method with no licence showed its five habits and
        // all eight days of steps in full, to anyone with an account — so the summary, the length and the
        // price are the offer, and the contents arrive with the licence.
        String access = access(m, therapistId);
        boolean owned = "granted".equals(access) || therapistId.equals(m.getTherapistId());
        if (m.getPriceCents() > 0 && !owned) {
            stepsOut = List.of();
            habitsOut = List.of();
        }
        return new MethodOut(m.getId(), m.getCode(), m.getKind(), uk ? m.getTitleUk() : m.getTitleEn(), uk ? m.getSummaryUk() : m.getSummaryEn(),
                m.getDays(), m.getPriceCents(), m.getCurrency(), m.getAuthor(), access,
                runs.countByMethodIdAndTherapistId(m.getId(), therapistId), therapistId.equals(m.getTherapistId()), m.getCopiedFrom(),
                m.getAppCode(), apps.app(m.getAppCode()).map(a -> a.name()).orElse(""),
                stepsOut, habitsOut);
    }

    private static String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    /**
     * Create or rewrite an own method from the content that came in from the editor.
     * Steps and rules are stored in both languages; the editor works in one of them, so we duplicate it into the other,
     * to keep the method whole should the therapist ever switch the language of the cabinet.
     */
    /**
     * A body is a free-form map, so every field in it arrives as whatever the caller typed. Casting it
     * straight to a Number or a List turned an ordinary mistake — `"days": "21"`, `"steps": "x"` —
     * into a 500 with a stack trace, where the contract says 422 and the name of the field.
     */
    static int intOf(Object v, String field) {
        if (v instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(v).strip());
        } catch (NumberFormatException e) {
            throw ApiException.unprocessable(field + ": a number is expected");
        }
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> rowsOf(Object v, String field) {
        if (!(v instanceof List<?> list)) throw ApiException.unprocessable(field + ": a list is expected");
        for (Object row : list) {
            if (!(row instanceof Map<?, ?>)) throw ApiException.unprocessable(field + ": a list of objects is expected");
        }
        return (List<Map<String, Object>>) list;
    }

    public Method save(Method m, Map<String, Object> body, String lang) {
        boolean uk = !"en".equals(lang);
        if (body.containsKey("title")) {
            String title = String.valueOf(body.get("title")).strip();
            if (title.isEmpty()) throw ApiException.unprocessable("title must not be blank");
            m.setTitleUk(title); m.setTitleEn(title);
        }
        if (body.containsKey("summary")) {
            String summary = body.get("summary") == null ? "" : String.valueOf(body.get("summary")).strip();
            m.setSummaryUk(summary); m.setSummaryEn(summary);
        }
        if (body.containsKey("kind")) {
            String kind = String.valueOf(body.get("kind"));
            if (!kind.matches("marathon|exercise|protocol")) throw ApiException.unprocessable("kind: invalid value");
            m.setKind(kind);
        }
        if (body.containsKey("days")) {
            int days = intOf(body.get("days"), "days");
            if (days < 1 || days > 365) throw ApiException.unprocessable("days out of range");
            m.setDays(days);
        }
        if (body.containsKey("steps") || body.containsKey("habits")) {
            var content = new LinkedHashMap<String, Object>(json.read(m.getContent(), Json.MAP, Map.of()));
            if (body.containsKey("steps")) {
                var in = rowsOf(body.get("steps"), "steps");
                var steps = new ArrayList<Map<String, Object>>();
                for (var s : in) {
                    int day = intOf(s.getOrDefault("day", 1), "step day");
                    if (day < 1 || day > m.getDays()) throw ApiException.unprocessable("step day out of range");
                    String kind = String.valueOf(s.getOrDefault("kind", "homework"));
                    if (!kind.matches("homework|journal")) throw ApiException.unprocessable("step kind: invalid value");
                    String title = String.valueOf(s.getOrDefault("title", "")).strip();
                    String text = String.valueOf(s.getOrDefault("text", "")).strip();
                    if (title.isEmpty() && text.isEmpty()) continue;
                    // ordered, and built in order: `Map.of` shuffles, and copying a shuffled map into a
                    // LinkedHashMap keeps the shuffle. The jsonb this lands in is read by people too.
                    var step = new LinkedHashMap<String, Object>();
                    step.put("day", day); step.put("kind", kind);
                    step.put("title_uk", title); step.put("title_en", title);
                    step.put("text_uk", text); step.put("text_en", text);
                    steps.add(step);
                }
                steps.sort(Comparator.comparingInt(x -> ((Number) x.get("day")).intValue()));
                content.put("steps", steps);
            }
            if (body.containsKey("habits")) {
                var in = rowsOf(body.get("habits"), "habits");
                var habits = new ArrayList<Map<String, Object>>();
                for (var h : in) {
                    String title = String.valueOf(h.getOrDefault("title", "")).strip();
                    if (title.isEmpty()) continue;
                    int perWeek = intOf(h.getOrDefault("days_per_week", 7), "days_per_week");
                    if (perWeek < 1 || perWeek > 7) throw ApiException.unprocessable("days_per_week out of range");
                    var habit = new LinkedHashMap<String, Object>();
                    habit.put("title_uk", title); habit.put("title_en", title);
                    habit.put("icon", String.valueOf(h.getOrDefault("icon", "")).strip());
                    habit.put("days_per_week", perWeek);
                    habits.add(habit);
                }
                content.put("habits", habits);
            }
            m.setContent(json.write(content));
        }
        return methods.save(m);
    }

    /** A copy of a catalogue method into the private ones: the same content, the therapist as the author, and the link kept in copied_from. */
    public Method copy(Long therapistId, Method src, String lang) {
        if (!"granted".equals(access(src, therapistId))) throw new ApiException(org.springframework.http.HttpStatus.FORBIDDEN, "no access to this method");
        boolean uk = !"en".equals(lang);
        var m = new Method();
        m.setTherapistId(therapistId);
        m.setCopiedFrom(src.getTherapistId() == null ? src.getId() : src.getCopiedFrom());
        m.setCode(src.getCode() + "-" + therapistId + "-" + System.currentTimeMillis() % 100000);
        m.setKind(src.getKind());
        String title = (uk ? src.getTitleUk() : src.getTitleEn());
        m.setTitleUk(title); m.setTitleEn(title);
        m.setSummaryUk(src.getSummaryUk()); m.setSummaryEn(src.getSummaryEn());
        m.setDays(src.getDays());
        m.setContent(src.getContent());
        m.setAuthor("");
        return methods.save(m);
    }

    public MethodLicense request(Long therapistId, Method m) {
        var l = licenses.findByTherapistIdAndMethodId(therapistId, m.getId()).orElseGet(() -> {
            var x = new MethodLicense(); x.setTherapistId(therapistId); x.setMethodId(m.getId()); return x;
        });
        return licenses.save(l);
    }

    public MethodRun start(Long therapistId, Long clientId, Method m, LocalDate startedOn, LocalDate today, String lang) {
        if (!"granted".equals(access(m, therapistId))) throw new ApiException(org.springframework.http.HttpStatus.FORBIDDEN, "no access to this method");
        if (!runs.findAllByClientIdAndStatus(clientId, "active").stream().filter(r -> r.getMethodId().equals(m.getId())).toList().isEmpty())
            throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "method already running for this client");
        var r = new MethodRun();
        r.setTherapistId(therapistId); r.setClientId(clientId); r.setMethodId(m.getId()); r.setStartedOn(startedOn);
        r = runs.save(r);
        // The method's habits go in straight away, for the whole term — unless an app delivers this
        // method, in which case its rules live in that app and a copy here is the same work on two
        // screens. The guard was in `MethodController` only, and this is a public service method.
        var content = json.read(m.getContent(), Json.MAP, Map.of());
        @SuppressWarnings("unchecked")
        var habitSpecs = (List<Map<String, Object>>) (deliveredByApp(m)
                ? List.<Map<String, Object>>of() : content.getOrDefault("habits", List.of()));
        boolean uk = !"en".equals(lang);
        for (var h : habitSpecs) {
            var x = new Habit();
            x.setTherapistId(therapistId); x.setClientId(clientId); x.setCreatedBy("therapist"); x.setMethodRunId(r.getId());
            x.setTitle(String.valueOf(h.get(uk ? "title_uk" : "title_en"))); x.setIcon(String.valueOf(h.getOrDefault("icon", "")));
            x.setDaysPerWeek(((Number) h.getOrDefault("days_per_week", 7)).intValue());
            habits.save(x);
        }
        // a backdated start: every step up to today becomes homework right away
        materialize(r, today, lang);
        return r;
    }

    /** The day of the assignment: 1 on the start day. */
    public static int dayOf(MethodRun r, LocalDate today) {
        return (int) ChronoUnit.DAYS.between(r.getStartedOn(), today) + 1;
    }

    /**
     * Creates homework for every step up to and including today that does not exist yet; finishes the
     * run once the term is over.
     *
     * <p>The guard against an app-delivered programme lives here, and not only in the one caller that
     * used to carry it. `materializeAll` filtered on `app_code`; `Jobs.methodSteps` — a cron at 06:05
     * that walks every active run on the instance — called this method directly and did not, so any
     * run that predates the marker kept minting LYRA homework for a programme Atlas is running. The
     * client never saw those rows, because `homeworkOwnedByApps` hides them from the portal; the
     * therapist saw all of them. A rule enforced at one of two call sites is not a rule.
     */
    public void materialize(MethodRun r, LocalDate today, String lang) {
        if (!"active".equals(r.getStatus())) return;
        var m = methods.findById(r.getMethodId()).orElseThrow();
        if (deliveredByApp(m)) return;
        int day = dayOf(r, today);
        var done = new HashSet<Integer>();
        steps.findAllByRunId(r.getId()).forEach(s -> done.add(s.getDay()));
        var content = json.read(m.getContent(), Json.MAP, Map.of());
        @SuppressWarnings("unchecked")
        var rawSteps = (List<Map<String, Object>>) content.getOrDefault("steps", List.of());
        boolean uk = !"en".equals(lang);
        for (var s : rawSteps) {
            int d = ((Number) s.get("day")).intValue();
            if (d > day || done.contains(d)) continue;
            var h = new Homework();
            h.setTherapistId(r.getTherapistId()); h.setClientId(r.getClientId());
            // a step may carry only a title or only a body: joining them unconditionally put
            // «Прогулянка — » on the client's task list, an em-dash with nothing after it
            String title = String.valueOf(s.getOrDefault(uk ? "title_uk" : "title_en", "")).strip();
            String text = String.valueOf(s.getOrDefault(uk ? "text_uk" : "text_en", "")).strip();
            h.setText(title.isEmpty() ? text : text.isEmpty() ? title : title + " — " + text);
            h.setDueOn(r.getStartedOn().plusDays(d - 1));
            h = homework.save(h);
            var st = new MethodRunStep(); st.setRunId(r.getId()); st.setDay(d); st.setHomeworkId(h.getId());
            steps.save(st);
        }
        if (day > m.getDays()) { r.setStatus("done"); r.setFinishedOn(r.getStartedOn().plusDays(m.getDays() - 1)); runs.save(r); }
    }

    /**
     * Turning today's step of a programme into homework.
     *
     * In its own transaction, and forgiving of the one thing that can go wrong: two requests for the
     * same portal at the same moment both find the day unmaterialised and both insert it, and the
     * unique index refuses the second. That is not an error anybody needs to hear about — the row the
     * other request wrote is the row this one wanted — but inside the portal's own transaction it
     * would have taken the whole page down with it, which is exactly what it did: nine of thirty
     * concurrent loads answered 409.
     */
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void materializeAll(Long clientId, LocalDate today, String lang) {
        // a programme delivered by an app is run by that app; `materialize` refuses it now, so this
        // is a list of runs, not a filter that has to be remembered
        runs.findAllByClientIdAndStatus(clientId, "active")
                .forEach(r -> materialize(r, today, lang));
    }

    /** A method the catalogue marks with an `app_code` is delivered by that app and never by LYRA. */
    private static boolean deliveredByApp(Method m) {
        return m.getAppCode() != null && !m.getAppCode().isBlank();
    }

    /**
     * Homework that belongs to a programme an app runs. Rows made before the app took the programme
     * over still exist, and they must not reappear in the client's own queue as loose tasks.
     */
    public Set<Long> homeworkOwnedByApps(Long clientId) {
        var owned = new HashSet<Long>();
        for (var r : runs.findAllByClientIdOrderByCreatedAtDesc(clientId)) {
            var m = methods.findById(r.getMethodId()).orElse(null);
            if (m == null || m.getAppCode() == null || m.getAppCode().isBlank()) continue;
            steps.findAllByRunId(r.getId()).forEach(st -> { if (st.getHomeworkId() != null) owned.add(st.getHomeworkId()); });
        }
        return owned;
    }

    /**
     * The therapist's side of the same list — and it has to hide the same rows.
     *
     * `forPortal` learned to skip a method an app delivers; this one did not, so the client card kept
     * showing the kaizen marathon as a LYRA run with numbers nobody was keeping: "завершено · день 3
     * з 21 · кроків 0 з 8", finished on the day it started. Worse, that ghost row carried Pause,
     * Resume, Finish and Delete — controls that wrote to a row Polaris Atlas does not read.
     */
    public List<RunOut> forClient(Long clientId, LocalDate today, String lang) {
        return runs.findAllByClientIdOrderByCreatedAtDesc(clientId).stream()
                .filter(r -> methods.findById(r.getMethodId())
                        .map(m -> m.getAppCode() == null || m.getAppCode().isBlank()).orElse(false))
                .map(r -> out(r, today, lang)).toList();
    }

    public RunOut out(MethodRun r, LocalDate today, String lang) {
        var m = methods.findById(r.getMethodId()).orElseThrow();
        var stepRows = steps.findAllByRunId(r.getId());
        var content = json.read(m.getContent(), Json.MAP, Map.of());
        @SuppressWarnings("unchecked")
        int total = ((List<Object>) content.getOrDefault("steps", List.of())).size();
        int done = 0;
        var ids = stepRows.stream().map(MethodRunStep::getHomeworkId).filter(Objects::nonNull).toList();
        if (!ids.isEmpty()) done = (int) homework.findAllById(ids).stream().filter(h -> h.getDoneAt() != null).count();
        int day = Math.min(m.getDays(), Math.max(0, dayOf(r, today)));
        return new RunOut(r.getId(), r.getClientId(), m.getId(), "en".equals(lang) ? m.getTitleEn() : m.getTitleUk(), m.getKind(),
                r.getStartedOn(), r.getStatus(), day, m.getDays(), done, total, r.getFinishedOn());
    }

    /**
     * A client's active methods for the portal: the title, the day, the rules and the steps — as identifiers.
     * The portal already has the details of the habits and the homework in its own response, so here there are only the links.
     */
    public List<Map<String, Object>> forPortal(Long clientId, LocalDate today, String lang) {
        var out = new ArrayList<Map<String, Object>>();
        for (var r : runs.findAllByClientIdOrderByCreatedAtDesc(clientId)) {
            if ("done".equals(r.getStatus()) && r.getFinishedOn() != null && r.getFinishedOn().isBefore(today.minusDays(14))) continue;
            var m = methods.findById(r.getMethodId()).orElse(null);
            if (m == null) continue;
            // A method the catalogue marks as delivered by an app is that app's, and the portal shows it
            // exactly once — inside the app's own tab. Without this the kaizen marathon appeared twice on
            // one screen: as a LYRA card and again inside Polaris Atlas, which is the duplication the
            // whole companion-app contract exists to prevent (Taras, 2026-09-19).
            if (m.getAppCode() != null && !m.getAppCode().isBlank()) continue;
            boolean uk = !"en".equals(lang);
            var row = new LinkedHashMap<String, Object>();
            row.put("run_id", r.getId());
            row.put("title", uk ? m.getTitleUk() : m.getTitleEn());
            row.put("summary", uk ? m.getSummaryUk() : m.getSummaryEn());
            row.put("kind", m.getKind());
            row.put("status", r.getStatus());
            row.put("started_on", r.getStartedOn().toString());
            row.put("days", m.getDays());
            row.put("day", Math.min(m.getDays(), Math.max(1, dayOf(r, today))));
            row.put("habit_ids", habits.findAllByMethodRunId(r.getId()).stream().map(Habit::getId).toList());
            row.put("steps", steps.findAllByRunId(r.getId()).stream()
                    .sorted(Comparator.comparingInt(MethodRunStep::getDay))
                    .map(s -> Map.of("day", s.getDay(), "homework_id", s.getHomeworkId())).toList());
            out.add(row);
        }
        return out;
    }

    public void remove(MethodRun r) {
        // the homework stays: it is already part of the client's history; the method's habits go away
        habits.deleteAll(habits.findAllByMethodRunId(r.getId()));
        runs.delete(r);
    }
}
