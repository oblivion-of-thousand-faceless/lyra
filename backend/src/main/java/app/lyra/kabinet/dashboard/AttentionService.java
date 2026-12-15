package app.lyra.kabinet.dashboard;

import app.lyra.kabinet.appointment.AppointmentRepository;
import app.lyra.kabinet.checkin.Checkin;
import app.lyra.kabinet.checkin.CheckinRepository;
import app.lyra.kabinet.client.Client;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.feed.RegionEvent;
import app.lyra.kabinet.feed.RegionEventRepository;
import app.lyra.kabinet.measure.Measure;
import app.lyra.kabinet.measure.MeasureRepository;
import app.lyra.kabinet.safety.SafetyPlanController;
import app.lyra.kabinet.safety.SafetyPlanRepository;
import app.lyra.kabinet.session.SessionRepository;
import app.lyra.kabinet.settings.SettingsService;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The "needs attention" rules in one place. The thresholds come from the therapist's settings,
 * and the defaults are evidence-based: 5 points on PHQ-9/GAD-7 is the reliable change threshold.
 * Everything is computed with aggregates over the whole client list, with no per-client query.
 * Alongside the reason code we return a hint key: a signal without a means of acting on it
 * works worse than a signal that comes with one.
 */
@Service
public class AttentionService {
    /** code — the machine code of the rule, detail — the short piece of evidence, hint — the i18n key for "what to do". */
    public record Reason(String code, String detail, String hint) {}

    private static final Instant NEVER = Instant.ofEpochSecond(0);

    private final MeasureRepository measures;
    private final SessionRepository sessions;
    private final AppointmentRepository appointments;
    private final CheckinRepository checkins;
    private final ClientRepository clients;
    private final SafetyPlanRepository safety;
    private final SafetyPlanController safetyOut;
    private final SettingsService settings;
    private final RegionEventRepository regionEvents;

    public AttentionService(MeasureRepository measures, SessionRepository sessions, AppointmentRepository appointments,
                            CheckinRepository checkins, ClientRepository clients, SafetyPlanRepository safety,
                            SafetyPlanController safetyOut, SettingsService settings, RegionEventRepository regionEvents) {
        this.regionEvents = regionEvents;
        this.measures = measures;
        this.sessions = sessions;
        this.appointments = appointments;
        this.checkins = checkins;
        this.clients = clients;
        this.safety = safety;
        this.safetyOut = safetyOut;
        this.settings = settings;
    }

    /**
     * The reasons per client; clients with no reasons are absent from the map. Every query inside is
     * keyed on the clients handed in — there is no therapist id here on purpose, because taking one
     * is what let this read the whole practice while answering about a single card.
     */
    public Map<Long, List<Reason>> forClients(List<Client> active,
                                              Map<String, Object> prefs, LocalDate day, ZoneId zone) {
        var out = new LinkedHashMap<Long, List<Reason>>();
        if (active.isEmpty()) return out;
        List<Long> ids = active.stream().map(Client::getId).toList();
        Map<Long, Client> byId = active.stream().collect(Collectors.toMap(Client::getId, c -> c));
        Instant now = Instant.now();

        int scoreDelta = settings.intOf(prefs, "attention_score_delta");
        int moodCount = settings.intOf(prefs, "attention_low_mood_count");
        int moodMax = settings.intOf(prefs, "attention_low_mood_max");
        int moodDays = settings.intOf(prefs, "attention_low_mood_days");
        int noSessionDays = settings.intOf(prefs, "attention_no_session_days");
        int quietDays = settings.intOf(prefs, "attention_quiet_days");
        boolean quietEnabled = settings.boolOf(prefs, "attention_quiet_enabled");

        // 1. high risk on the client card
        for (Client c : active) {
            if ("high".equals(c.getRiskLevel())) add(out, c, new Reason("risk_high", "", "attention.hint.risk_high"));
        }

        // 2-3. measures: a worrying answer, and a worsening by the score threshold
        // by the clients asked about, not by the practice: this is also the path a single client card
        // takes, and it was reading sixty days of everybody's questionnaires to then throw all but one away
        Map<Long, List<Measure>> recent = measures.filledSinceFor(ids, now.minus(Duration.ofDays(60))).stream()
                .collect(Collectors.groupingBy(Measure::getClientId));
        for (var e : recent.entrySet()) {
            Client c = byId.get(e.getKey());
            var byInstrument = e.getValue().stream().collect(Collectors.groupingBy(Measure::getInstrument));
            for (var inst : byInstrument.entrySet()) {
                var list = inst.getValue().stream().sorted(Comparator.comparing(Measure::getFilledAt).reversed()).toList();
                Measure last = list.getFirst();
                if (last.isRiskFlag() && last.getFilledAt().isAfter(now.minus(Duration.ofDays(30)))) {
                    add(out, c, new Reason("measure_risk", inst.getKey(), "attention.hint.measure_risk"));
                }
                if (list.size() >= 2 && !"wellbeing".equals(inst.getKey())
                        && last.getScore() - list.get(1).getScore() >= scoreDelta) {
                    add(out, c, new Reason("score_worse", inst.getKey() + ":" + list.get(1).getScore() + "→" + last.getScore(),
                            "attention.hint.score_worse"));
                }
            }
        }

        // 4. an active client with no session for longer than the threshold and with no appointment planned
        Map<Long, Optional<LocalDate>> lastHeld = new HashMap<>();
        sessions.statsByClient(ids).forEach(r -> lastHeld.put((Long) r[0], Optional.ofNullable((LocalDate) r[1])));
        Set<Long> hasPlanned = new HashSet<>();
        appointments.nextPlannedByClient(ids, now).forEach(r -> hasPlanned.add((Long) r[0]));
        for (Client c : active) {
            if (!"active".equals(c.getStatus())) continue;
            var last = lastHeld.getOrDefault(c.getId(), Optional.empty());
            if (last.isEmpty() || !last.get().isBefore(day.minusDays(noSessionDays)) || hasPlanned.contains(c.getId())) continue;
            // the threshold is configurable, so the reason code carries no number, while the detail carries the real day count
            // "how many days|when it last happened": the number goes into the label as a parameter, the date stays a detail
            add(out, c, new Reason("no_session",
                    java.time.temporal.ChronoUnit.DAYS.between(last.get(), day) + "|" + last.get(),
                    "attention.hint.no_session"));
        }

        // 5. low mood several times in a row in the portal
        Map<Long, List<Checkin>> lastMoods = checkins.lastNByClient(ids, moodCount).stream()
                .collect(Collectors.groupingBy(Checkin::getClientId));
        for (Client c : active) {
            var last = lastMoods.getOrDefault(c.getId(), List.of());
            if (last.size() < moodCount) continue;
            if (!last.stream().allMatch(x -> x.getMood() <= moodMax)) continue;
            if (!last.getFirst().getAt().isAfter(now.minus(Duration.ofDays(moodDays)))) continue;
            // the number in front is the therapist's own setting: the code said «three» while the rule
            // counted whatever they had set, so a practice using five read «Три низькі настрої поспіль»
            add(out, c, new Reason("mood_low", moodCount + "|"
                    + last.stream().map(x -> String.valueOf(x.getMood())).collect(Collectors.joining(",")),
                    "attention.hint.mood_low"));
        }

        // 6. high risk with no safety plan
        for (Client c : active) {
            if ("high".equals(c.getRiskLevel()) && !safetyOut.out(c.getId(), safety.findByClientId(c.getId()).orElse(null)).filled()) {
                add(out, c, new Reason("safety_plan_missing", "", "attention.hint.safety_plan"));
            }
        }

        // 7. gone quiet in the portal: used to be active and is now silent. Does not fire for those
        //    who never used the portal at all, nor for those who abandoned it long ago.
        if (quietEnabled) {
            for (Object[] row : clients.portalActivityByClient(ids)) {
                Long clientId = ((Number) row[0]).longValue();
                Instant lastActivity = row[1] instanceof Timestamp ts ? ts.toInstant() : (Instant) row[1];
                Client c = byId.get(clientId);
                if (c == null || lastActivity == null || !lastActivity.isAfter(NEVER)) continue;
                boolean quietNow = lastActivity.isBefore(now.minus(Duration.ofDays(quietDays)));
                boolean recentEnough = lastActivity.isAfter(now.minus(Duration.ofDays(quietDays + 30L)));
                if (quietNow && recentEnough) {
                    add(out, c, new Reason("portal_quiet", String.valueOf(Duration.between(lastActivity, now).toDays()),
                            "attention.hint.portal_quiet"));
                }
            }
        }
        // 8. an event at the client's location: an air raid alert or a natural disaster in the last 12 hours.
        // Ukraine is matched by oblast (that is exactly how the alerts arrive), the rest of the world by country,
        // because we do not know other countries' administrative subdivisions and GDACS only gives the country.
        if (settings.boolOf(prefs, "attention_events_enabled")) {
            Instant last12h = now.minus(Duration.ofHours(12));
            var regions = active.stream().map(Client::getRegionCode).filter(Objects::nonNull).distinct().toList();
            var countries = active.stream().filter(c -> c.getRegionCode() == null)
                    .map(Client::getCountryCode).filter(Objects::nonNull)
                    .filter(code -> !"UA".equalsIgnoreCase(code)).distinct().toList();
            Map<String, List<RegionEvent>> byRegion = regions.isEmpty() ? Map.of()
                    : regionEvents.activeFor(regions, last12h).stream().collect(Collectors.groupingBy(RegionEvent::getRegionCode));
            Map<String, List<RegionEvent>> byCountry = countries.isEmpty() ? Map.of()
                    : regionEvents.activeForCountries(countries, last12h).stream().collect(Collectors.groupingBy(RegionEvent::getCountryCode));
            for (Client c : active) {
                var list = c.getRegionCode() != null ? byRegion.get(c.getRegionCode()) : byCountry.get(c.getCountryCode());
                if (list == null || list.isEmpty()) continue;
                var e = list.getFirst();
                // "kind|where exactly": the kind is translated on the frontend, the place comes from the source
                add(out, c, new Reason("region_event", e.getKind() + "|" + e.getTitle(), "attention.hint.region_event"));
            }
        }
        return out;
    }

    private static void add(Map<Long, List<Reason>> out, Client c, Reason r) {
        var list = out.computeIfAbsent(c.getId(), k -> new ArrayList<>());
        if (list.stream().noneMatch(x -> x.code().equals(r.code()))) list.add(r);
    }
}
