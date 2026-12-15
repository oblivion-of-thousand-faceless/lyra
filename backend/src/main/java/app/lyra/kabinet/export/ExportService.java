package app.lyra.kabinet.export;

import app.lyra.kabinet.app.ClientAppRepository;
import app.lyra.kabinet.appointment.AppointmentRepository;
import app.lyra.kabinet.appointment.ChangeRequestRepository;
import app.lyra.kabinet.appointment.SessionPackageRepository;
import app.lyra.kabinet.audit.AccessLogRepository;
import app.lyra.kabinet.billing.PaymentRepository;
import app.lyra.kabinet.billing.ProductFeedbackRepository;
import app.lyra.kabinet.checkin.CheckinRepository;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.document.DocumentRepository;
import app.lyra.kabinet.goal.GoalRepository;
import app.lyra.kabinet.habit.HabitCheckRepository;
import app.lyra.kabinet.habit.HabitRepository;
import app.lyra.kabinet.journal.JournalRepository;
import app.lyra.kabinet.measure.MeasureRepository;
import app.lyra.kabinet.message.MessageRepository;
import app.lyra.kabinet.method.MethodRunRepository;
import app.lyra.kabinet.safety.SafetyPlanRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything the practice holds about one person, beyond the six things the export used to carry.
 *
 * The header of `ExportController` has always promised "everything about a client" and the test that
 * guarded it was called `export_contains_everything_about_client_and_nothing_foreign` — while the
 * body held the client, the intake, sessions, notes, homework and consents, and nothing else. A
 * person asking for their copy under GDPR 15 got no questionnaires, no check-ins, no journal, no
 * goals or habits, no safety plan, no payments, no appointments and no conversation. A promise that
 * broad is either kept or not made; this keeps it.
 *
 * Documents are listed, not embedded: the bytes are downloaded one at a time from their own endpoint,
 * and a base64 archive inside a JSON is not a file anybody can open.
 */
@Service
@Transactional(readOnly = true)
public class ExportService {
    private static final LocalDate DAWN = LocalDate.of(1970, 1, 1);

    private final MeasureRepository measures;
    private final CheckinRepository checkins;
    private final JournalRepository journal;
    private final GoalRepository goals;
    private final HabitRepository habits;
    private final HabitCheckRepository habitChecks;
    private final SafetyPlanRepository safety;
    private final DocumentRepository documents;
    private final PaymentRepository payments;
    private final SessionPackageRepository packages;
    private final AppointmentRepository appointments;
    private final MessageRepository messages;
    private final MethodRunRepository runs;
    private final ClientAppRepository apps;
    private final AccessLogRepository access;
    private final ChangeRequestRepository changes;
    private final ProductFeedbackRepository feedback;
    private final Json json;

    public ExportService(MeasureRepository measures, CheckinRepository checkins, JournalRepository journal,
                         GoalRepository goals, HabitRepository habits, HabitCheckRepository habitChecks,
                         SafetyPlanRepository safety, DocumentRepository documents, PaymentRepository payments,
                         SessionPackageRepository packages, AppointmentRepository appointments,
                         MessageRepository messages, MethodRunRepository runs, ClientAppRepository apps,
                         AccessLogRepository access, ChangeRequestRepository changes,
                         ProductFeedbackRepository feedback,
                         Json json) {
        this.measures = measures; this.checkins = checkins; this.journal = journal; this.goals = goals;
        this.habits = habits; this.habitChecks = habitChecks; this.safety = safety; this.documents = documents;
        this.payments = payments; this.packages = packages; this.appointments = appointments;
        this.messages = messages; this.runs = runs; this.apps = apps; this.access = access;
        this.changes = changes; this.feedback = feedback; this.json = json;
    }

    /** Writes every remaining domain into `body`, each under its own key. */
    public void addEverythingElse(Map<String, Object> body, Long clientId) {
        body.put("measures", measures.findAllByClientIdOrderByRequestedAtDesc(clientId).reversed().stream()
                .map(m -> row("id", m.getId(), "instrument", m.getInstrument(),
                        "answers", json.read(m.getAnswers(), Json.INTS, List.of()), "score", m.getScore(),
                        "band", m.getBand(), "risk_flag", m.isRiskFlag(), "filled_by", m.getFilledBy(),
                        "requested_at", m.getRequestedAt(), "filled_at", m.getFilledAt())).toList());

        body.put("checkins", checkins.findAllByClientIdOrderByAtDesc(clientId).reversed().stream()
                .map(c -> row("id", c.getId(), "mood", c.getMood(), "note", c.getNote(),
                        "tags", json.read(c.getTags(), Json.STRINGS, List.of()), "at", c.getAt())).toList());

        // Never a private entry. The flag is the one thing in this product a person can keep from their
        // therapist, and this file is downloaded by the therapist: the completeness of an export does not
        // outrank it. The client's own copy, which does carry them, comes from their own portal.
        body.put("journal", journal.findAllByClientIdAndPrivateEntryFalseOrderByAtDesc(clientId).reversed().stream()
                .map(e -> row("id", e.getId(), "kind", e.getKind(), "text", e.getText(), "mood", e.getMood(),
                        "tags", json.read(e.getTags(), Json.STRINGS, List.of()),
                        "fields", json.read(e.getFields(), Json.MAP, Map.of()),
                        "at", e.getAt())).toList());

        body.put("goals", goals.findAllByClientIdOrderByStatusAscCreatedAtAsc(clientId).stream()
                .map(g -> row("id", g.getId(), "title", g.getTitle(), "description", g.getDescription(),
                        "status", g.getStatus(), "target_on", g.getTargetOn(), "closed_at", g.getClosedAt(),
                        "created_by", g.getCreatedBy(), "created_at", g.getCreatedAt())).toList());

        body.put("habits", habits.findAllByClientIdOrderByCreatedAtAsc(clientId).stream()
                .map(h -> row("id", h.getId(), "title", h.getTitle(), "icon", h.getIcon(),
                        "days_per_week", h.getDaysPerWeek(), "created_by", h.getCreatedBy(),
                        "method_run_id", h.getMethodRunId(), "archived_at", h.getArchivedAt(),
                        "created_at", h.getCreatedAt(),
                        "checks", habitChecks.findAllByHabitIdAndDayGreaterThanEqualOrderByDayAsc(h.getId(), DAWN)
                                .stream().map(x -> x.getDay()).toList())).toList());

        body.put("safety_plan", safety.findByClientId(clientId)
                .map(p -> row("updated_at", p.getUpdatedAt(), "sections", json.read(p.getSections(), Json.MAP, Map.of())))
                .orElse(null));

        // listed, not embedded: the bytes have their own endpoint
        body.put("documents", documents.findAllByClientIdOrderByUploadedAtDesc(clientId).reversed().stream()
                .map(d -> row("id", d.getId(), "filename", d.getFilename(), "mime", d.getMime(), "size", d.getSize(),
                        "shared_with_client", d.isSharedWithClient(), "uploaded_at", d.getUploadedAt())).toList());

        body.put("payments", payments.findAllByClientIdOrderByPaidOnDescIdDesc(clientId).reversed().stream()
                .map(p -> row("id", p.getId(), "session_id", p.getSessionId(), "amount", p.getAmount(),
                        "currency", p.getCurrency(), "method", p.getMethod(), "paid_on", p.getPaidOn(),
                        "note", p.getNote())).toList());

        body.put("packages", packages.findAllByClientIdOrderByCreatedAtDesc(clientId).reversed().stream()
                .map(p -> row("id", p.getId(), "total", p.getTotal(), "payment_id", p.getPaymentId(),
                        "expires_on", p.getExpiresOn(), "note", p.getNote(), "created_at", p.getCreatedAt())).toList());

        body.put("appointments", appointments.findAllByClientIdOrderByStartsAtDesc(clientId).reversed().stream()
                .map(a -> row("id", a.getId(), "starts_at", a.getStartsAt(), "ends_at", a.getEndsAt(),
                        "kind", a.getKind(), "status", a.getStatus(), "location", a.getLocation(),
                        "note", a.getNote(), "session_id", a.getSessionId())).toList());

        body.put("messages", messages.findAllByClientIdAndIdGreaterThanOrderBySentAtAscIdAsc(clientId, 0L).stream()
                .map(m -> row("id", m.getId(), "sender", m.getSender(), "body", m.getBody(),
                        "sent_at", m.getSentAt())).toList());

        body.put("method_runs", runs.findAllByClientIdOrderByCreatedAtDesc(clientId).reversed().stream()
                .map(r -> row("id", r.getId(), "method_id", r.getMethodId(), "status", r.getStatus(),
                        "started_on", r.getStartedOn(), "finished_on", r.getFinishedOn())).toList());

        // revoked connections included: a `revoked_at` that is always null is a field pretending to say
        // something, and which apps a person had and when access ended is part of their own history
        var links = new ArrayList<Map<String, Object>>();
        apps.findAllByClientIdOrderByCreatedAtAsc(clientId)
                .forEach(l -> links.add(row("id", l.getId(), "app_code", l.getAppCode(),
                        "created_at", l.getCreatedAt(), "revoked_at", l.getRevokedAt(), "kept_at", l.getKeptAt())));
        body.put("apps", links);

        // Who opened the record and when — without the address. That address is the therapist's own,
        // stamped from their authenticated request, and this file is handed to the client: a copy of one
        // person's data is not a log of another person's whereabouts.
        // what the client asked of the schedule themselves — the one thing the portal writes about it
        body.put("change_requests", changes.findAllByClientIdOrderByCreatedAtDesc(clientId).reversed().stream()
                .map(r -> row("id", r.getId(), "appointment_id", r.getAppointmentId(), "kind", r.getKind(),
                        "proposed_at", r.getProposedAt(), "note", r.getNote(), "status", r.getStatus(),
                        "created_at", r.getCreatedAt(), "decided_at", r.getDecidedAt())).toList());

        body.put("feedback", feedback.findAllByClientIdOrderByIdDesc(clientId).reversed().stream()
                .map(f -> row("id", f.getId(), "body", f.getBody())).toList());


        body.put("access_log", access.findTop200ByClientIdOrderByAtDesc(clientId).reversed().stream()
                .map(a -> row("id", a.getId(), "action", a.getAction(), "at", a.getAt())).toList());
    }

    /** `Map.of` refuses a null value and loses the order; an export needs both. */
    private static Map<String, Object> row(Object... kv) {
        var out = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < kv.length; i += 2) out.put(String.valueOf(kv[i]), kv[i + 1]);
        return out;
    }
}
