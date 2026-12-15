package app.lyra.kabinet.client;

import app.lyra.kabinet.appointment.AppointmentRepository;
import app.lyra.kabinet.checkin.CheckinRepository;
import app.lyra.kabinet.client.ClientDtos.ClientOut;
import app.lyra.kabinet.client.ClientDtos.Summary;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.homework.HomeworkRepository;
import app.lyra.kabinet.measure.Measure;
import app.lyra.kabinet.measure.MeasureRepository;
import app.lyra.kabinet.session.SessionRepository;
import app.lyra.kabinet.session.TherapySession;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@Service
public class ClientService {
    private final ClientRepository repo;
    private final Json json;
    private final SessionRepository sessions;
    private final AppointmentRepository appointments;
    private final HomeworkRepository homework;
    private final MeasureRepository measures;
    private final CheckinRepository checkins;

    public ClientService(ClientRepository repo, Json json, @Lazy SessionRepository sessions, @Lazy AppointmentRepository appointments,
                         @Lazy HomeworkRepository homework, @Lazy MeasureRepository measures, @Lazy CheckinRepository checkins) {
        this.repo = repo;
        this.json = json;
        this.sessions = sessions;
        this.appointments = appointments;
        this.homework = homework;
        this.measures = measures;
        this.checkins = checkins;
    }

    /** A client is always looked up within the therapist's scope: someone else's id gives 404, not 403, so that existence is not confirmed. */
    public Client getOwned(Long therapistId, Long clientId) {
        return repo.findByIdAndTherapistId(clientId, therapistId).orElseThrow(() -> ApiException.notFound("client"));
    }

    public List<String> tags(Client c) {
        return json.read(c.getTags(), Json.STRINGS, List.of());
    }

    public ClientOut out(Client c) {
        return out(c, true);
    }

    public ClientOut out(Client c, Summary s) {
        return new ClientOut(c.getId(), c.getName(), c.getChannel(), c.getStatus(), c.getStartedOn(),
                c.getRate(), c.getFrequency(), c.getNote(), c.getArchivedAt(), c.getCreatedAt(), c.getUpdatedAt(),
                tags(c), c.getEmail(), c.getPhone(), c.getRiskLevel(), c.getFeeDefault(), c.getCurrency(),
                c.getCity(), c.getCountryCode(), c.getRegionCode(),
                c.getClosedAt(), c.getClosingNote(), c.getClosingPlan(), s);
    }

    /**
     * Summaries for the client list: six queries for the whole list (group by / distinct on), not six per client.
     * For 200 clients that is 6 database round trips instead of 1,200.
     */
    public Map<Long, Summary> summaries(List<Client> cs) {
        if (cs.isEmpty()) return Map.of();
        List<Long> ids = cs.stream().map(Client::getId).toList();
        Instant now = Instant.now();
        Map<Long, Object[]> sess = new HashMap<>();
        sessions.statsByClient(ids).forEach(r -> sess.put((Long) r[0], r));
        Map<Long, Instant> next = new HashMap<>();
        appointments.nextPlannedByClient(ids, now).forEach(r -> next.put((Long) r[0], (Instant) r[1]));
        Map<Long, Long> open = new HashMap<>();
        homework.openCountByClient(ids).forEach(r -> open.put((Long) r[0], (Long) r[1]));
        Map<Long, Long> pending = new HashMap<>();
        measures.pendingCountByClient(ids).forEach(r -> pending.put((Long) r[0], (Long) r[1]));
        Map<Long, Measure> lastM = new HashMap<>();
        measures.lastFilledByClient(ids).forEach(m -> lastM.put(m.getClientId(), m));
        Map<Long, Integer> mood = new HashMap<>();
        checkins.lastThreeByClient(ids).forEach(x -> mood.putIfAbsent(x.getClientId(), x.getMood()));  // the first one is the most recent
        Map<Long, Summary> out = new HashMap<>();
        for (Client c : cs) {
            Object[] s = sess.get(c.getId());
            Measure m = lastM.get(c.getId());
            out.put(c.getId(), new Summary(s == null ? null : (LocalDate) s[1], next.get(c.getId()),
                    open.getOrDefault(c.getId(), 0L).intValue(), s == null ? 0 : ((Long) s[2]).intValue(),
                    m == null ? null : m.getInstrument(), m == null ? null : m.getScore(), m == null ? null : m.getBand(),
                    mood.get(c.getId()), pending.getOrDefault(c.getId(), 0L).intValue(), 0));
        }
        return out;
    }

    public ClientOut out(Client c, boolean withSummary) {
        return new ClientOut(c.getId(), c.getName(), c.getChannel(), c.getStatus(), c.getStartedOn(),
                c.getRate(), c.getFrequency(), c.getNote(), c.getArchivedAt(), c.getCreatedAt(), c.getUpdatedAt(),
                tags(c), c.getEmail(), c.getPhone(), c.getRiskLevel(), c.getFeeDefault(), c.getCurrency(),
                c.getCity(), c.getCountryCode(), c.getRegionCode(),
                c.getClosedAt(), c.getClosingNote(), c.getClosingPlan(),
                withSummary ? summary(c) : null);
    }

    /**
     * A summary is six queries per client, each returning one row or a number via an index (LIMIT 1 / COUNT).
     * There are deliberately no full lists here: a client's history grows for years, a list card does not.
     */
    public Summary summary(Client c) {
        LocalDate last = sessions.findFirstByClientIdOrderByHeldOnDescIdDesc(c.getId()).map(TherapySession::getHeldOn).orElse(null);
        var next = appointments.findFirstByClientIdAndStatusAndStartsAtGreaterThanEqualOrderByStartsAtAsc(c.getId(), "planned", Instant.now()).map(a -> a.getStartsAt()).orElse(null);
        int open = (int) homework.countByClientIdAndDoneAtIsNull(c.getId());
        Measure lastM = measures.findFirstByClientIdAndFilledAtIsNotNullOrderByFilledAtDesc(c.getId()).orElse(null);
        int pending = (int) measures.countByClientIdAndFilledAtIsNull(c.getId());
        Integer mood = checkins.findFirstByClientIdOrderByAtDesc(c.getId()).map(x -> x.getMood()).orElse(null);
        return new Summary(last, next, open, (int) sessions.countByClientId(c.getId()),
                lastM == null ? null : lastM.getInstrument(), lastM == null ? null : lastM.getScore(), lastM == null ? null : lastM.getBand(),
                mood, pending, 0);
    }

    public List<Client> list(Long therapistId, String q, boolean archived, String status, String tag) {
        var rows = archived
                ? repo.findAllByTherapistIdAndArchivedAtIsNotNull(therapistId)
                : repo.findAllByTherapistIdAndArchivedAtIsNull(therapistId);
        String needle = q == null ? "" : q.strip().toLowerCase(Locale.ROOT);
        if (!needle.isEmpty()) {
            rows = rows.stream().filter(c -> c.getName().toLowerCase(Locale.ROOT).contains(needle)
                    || c.getNote().toLowerCase(Locale.ROOT).contains(needle)
                    || c.getTags().toLowerCase(Locale.ROOT).contains(needle)).toList();
        }
        if (status != null && !status.isBlank()) rows = rows.stream().filter(c -> c.getStatus().equals(status)).toList();
        if (tag != null && !tag.isBlank()) rows = rows.stream().filter(c -> tags(c).contains(tag)).toList();
        // active first, then paused, then finished; within each group — by name
        Map<String, Integer> order = Map.of("active", 0, "paused", 1, "finished", 2);
        return rows.stream().sorted(Comparator
                .comparing((Client c) -> order.getOrDefault(c.getStatus(), 9))
                .thenComparing(c -> c.getName().toLowerCase(Locale.ROOT))).toList();
    }

    public Client create(Long therapistId, ClientDtos.ClientIn in) {
        var c = new Client();
        c.setTherapistId(therapistId);
        c.setName(in.name().strip());
        c.setChannel(nz(in.channel()));
        c.setStatus(in.status() == null ? "active" : in.status());
        c.setStartedOn(in.startedOn());
        c.setRate(nz(in.rate()));
        c.setFrequency(nz(in.frequency()));
        c.setNote(nz(in.note()));
        c.setTags(json.write(cleanTags(in.tags())));
        c.setEmail(nz(in.email()).strip().toLowerCase(Locale.ROOT));
        c.setPhone(nz(in.phone()).strip());
        c.setRiskLevel(nz(in.riskLevel()));
        c.setFeeDefault(in.feeDefault());
        if (in.currency() != null) c.setCurrency(in.currency());
        if (in.countryCode() != null) c.setCountryCode(in.countryCode());
        c.setCity(nz(in.city()).strip());
        c.setRegionCode(RegionLookup.regionOf(c.getCity(), c.getCountryCode()));
        return repo.save(c);
    }

    static List<String> cleanTags(List<String> tags) {
        if (tags == null) return List.of();
        var out = new LinkedHashSet<String>();
        for (String t : tags) {
            if (t == null) continue;
            String s = t.strip().replaceAll("\\s+", " ");
            if (!s.isEmpty() && s.length() <= 40) out.add(s);
        }
        return new ArrayList<>(out);
    }

    /** Partial update: only the keys that were passed are changed (exclude_unset semantics). */
    @SuppressWarnings("unchecked")
    public Client patch(Client c, Map<String, Object> body) {
        for (var e : body.entrySet()) {
            Object v = e.getValue();
            switch (e.getKey()) {
                case "name" -> {
                    String name = v == null ? "" : String.valueOf(v).strip();
                    if (name.isEmpty() || name.length() > 200) throw ApiException.unprocessable("name must not be blank");
                    c.setName(name);
                }
                case "channel" -> c.setChannel(oneOf(v, ClientDtos.CHANNELS, "channel"));
                case "status" -> c.setStatus(oneOf(v, ClientDtos.STATUSES, "status"));
                case "risk_level" -> c.setRiskLevel(oneOf(v, ClientDtos.RISKS, "risk_level"));
                case "started_on" -> c.setStartedOn(v == null ? null : parseDate(v));
                case "rate" -> c.setRate(limited(v, 100, "rate"));
                case "frequency" -> c.setFrequency(limited(v, 100, "frequency"));
                case "note" -> c.setNote(nz(v == null ? null : String.valueOf(v)));
                case "email" -> c.setEmail(limited(v, 254, "email").strip().toLowerCase(Locale.ROOT));
                case "phone" -> c.setPhone(limited(v, 40, "phone").strip());
                case "tags" -> {
                    if (v != null && !(v instanceof List)) throw ApiException.unprocessable("tags must be a list");
                    c.setTags(json.write(cleanTags(v == null ? null : ((List<Object>) v).stream().map(String::valueOf).toList())));
                }
                case "fee_default" -> c.setFeeDefault(v == null ? null : ApiException.decimal(v, "fee_default"));
                // a currency we do not recognise used to be dropped on the floor and answered 200 with
                // the old value still in place: a save that saved something else and said nothing
                case "currency" -> {
                    if (v != null) {
                        if (!String.valueOf(v).matches("[A-Z]{3}")) throw ApiException.unprocessable("currency: invalid_value");
                        c.setCurrency(String.valueOf(v));
                    }
                }
                case "city" -> {
                    c.setCity(limited(v, 120, "city").strip());
                    c.setRegionCode(RegionLookup.regionOf(c.getCity(), c.getCountryCode()));
                }
                case "country_code" -> {
                    String cc = v == null ? "UA" : String.valueOf(v).strip().toUpperCase(java.util.Locale.ROOT);
                    if (!cc.matches("[A-Z]{2}")) throw ApiException.unprocessable("country_code: invalid value");
                    c.setCountryCode(cc);
                    c.setRegionCode(RegionLookup.regionOf(c.getCity(), cc));
                }
                default -> { /* unknown keys are ignored: a newer frontend may send a field this version has not heard of */ }
            }
        }
        return repo.save(c);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String oneOf(Object v, String allowed, String field) {
        String s = v == null ? "" : String.valueOf(v);
        if (!s.matches(allowed)) throw ApiException.unprocessable(field + ": invalid value");
        return s;
    }

    private static String limited(Object v, int max, String field) {
        String s = v == null ? "" : String.valueOf(v);
        if (s.length() > max) throw ApiException.unprocessable(field + ": too long");
        return s;
    }

    public static LocalDate parseDate(Object v) {
        try {
            return LocalDate.parse(String.valueOf(v));
        } catch (Exception e) {
            throw ApiException.unprocessable("invalid date");
        }
    }
}
