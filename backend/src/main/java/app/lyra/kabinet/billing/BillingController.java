package app.lyra.kabinet.billing;

import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.session.SessionRepository;
import app.lyra.kabinet.settings.SettingsService;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Payment tracking: a session has a rate and a payment settles it. There is deliberately no card acquiring. */
@RestController
@RequestMapping("/api")
@Transactional
public class BillingController {
    public static final String METHODS = "|cash|card|transfer|platform";

    /** A block of sessions paid for in advance; `total` is how many it holds, never how many are left. */
    public record PackageIn(@NotNull Integer total, Long paymentId, LocalDate expiresOn, String note) {}

    public record PaymentIn(@NotNull @Positive BigDecimal amount, String currency, @Pattern(regexp = METHODS) String method,
                            LocalDate paidOn, Long sessionId, String note) {}

    public record PaymentOut(Long id, Long clientId, Long sessionId, BigDecimal amount, String currency, String method,
                             LocalDate paidOn, String note) {
        static PaymentOut of(Payment p) {
            return new PaymentOut(p.getId(), p.getClientId(), p.getSessionId(), p.getAmount(), p.getCurrency(), p.getMethod(), p.getPaidOn(), p.getNote());
        }
    }

    private final PaymentRepository payments;
    private final SessionRepository sessions;
    private final ClientService clients;
    private final ClientRepository clientRepo;
    private final CurrentTherapist current;
    private final app.lyra.kabinet.appointment.SessionPackageRepository packages;
    private final app.lyra.kabinet.appointment.AppointmentRepository appointments;
    private final SettingsService settings;

    public BillingController(PaymentRepository payments, SessionRepository sessions, ClientService clients,
                             ClientRepository clientRepo, CurrentTherapist current,
                             app.lyra.kabinet.appointment.SessionPackageRepository packages,
                             app.lyra.kabinet.appointment.AppointmentRepository appointments,
                             SettingsService settings) {
        this.settings = settings;
        this.payments = payments;
        this.sessions = sessions;
        this.clients = clients;
        this.clientRepo = clientRepo;
        this.current = current;
        this.packages = packages;
        this.appointments = appointments;
    }

    // ------------------------------------------------------------- packages of sessions

    private Map<String, Object> packageOut(app.lyra.kabinet.appointment.SessionPackage p) {
        int used = appointments.countUsedInPackage(p.getId());
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("total", p.getTotal());
        m.put("used", used);
        m.put("left", Math.max(0, p.getTotal() - used));
        m.put("note", p.getNote());
        m.put("expires_on", p.getExpiresOn());
        m.put("payment_id", p.getPaymentId());
        m.put("created_at", p.getCreatedAt());
        return m;
    }

    @GetMapping("/clients/{clientId}/packages")
    List<Map<String, Object>> listPackages(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return packages.findAllByClientIdOrderByCreatedAtDesc(clientId).stream().map(this::packageOut).toList();
    }

    @PostMapping("/clients/{clientId}/packages")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Object> createPackage(@PathVariable Long clientId, @Valid @RequestBody PackageIn in) {
        clients.getOwned(current.id(), clientId);
        if (in.total() == null || in.total() < 1 || in.total() > 100) throw ApiException.unprocessable("total");
        var p = new app.lyra.kabinet.appointment.SessionPackage();
        p.setTherapistId(current.id());
        p.setClientId(clientId);
        p.setTotal(in.total());
        p.setNote(in.note() == null ? "" : in.note().strip());
        p.setExpiresOn(in.expiresOn());
        if (in.paymentId() != null) {
            var pay = payments.findByIdAndTherapistId(in.paymentId(), current.id())
                    .orElseThrow(() -> ApiException.notFound("payment"));
            if (!pay.getClientId().equals(clientId)) throw ApiException.unprocessable("payment belongs to another client");
            p.setPaymentId(pay.getId());
        }
        return packageOut(packages.save(p));
    }

    /** Which package a meeting is drawn from. Passing null takes it back out of the block. */
    @PostMapping("/appointments/{id}/package")
    Map<String, Object> attach(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var a = appointments.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("appointment"));
        Object raw = body.get("package_id");
        if (raw == null || "".equals(raw)) {
            a.setSessionPackageId(null);
        } else {
            long packageId;
            try {
                packageId = raw instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(raw));
            } catch (NumberFormatException e) {
                throw ApiException.unprocessable("package_id");
            }
            var p = packages.findByIdAndTherapistId(packageId, current.id())
                    .orElseThrow(() -> ApiException.notFound("package"));
            if (!p.getClientId().equals(a.getClientId())) throw ApiException.unprocessable("package belongs to another client");
            // a block that is already spent is not a block to draw from: over-drawing was invisible on
            // both screens, because both clamped the remainder at zero
            boolean counts = "held".equals(a.getStatus()) || "no_show".equals(a.getStatus());
            if (counts && appointments.countUsedInPackage(p.getId()) >= p.getTotal()) {
                throw ApiException.unprocessable("package is full");
            }
            a.setSessionPackageId(p.getId());
        }
        appointments.save(a);
        return Map.of("appointment_id", a.getId(), "package_id", a.getSessionPackageId() == null ? "" : a.getSessionPackageId());
    }

    @DeleteMapping("/packages/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deletePackage(@PathVariable Long id) {
        var p = packages.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("package"));
        // sessions already drawn from it would have their link quietly set to null by the foreign key,
        // and the record of what was paid for would be gone with no way back
        if (appointments.countUsedInPackage(p.getId()) > 0) throw ApiException.unprocessable("package is in use");
        packages.delete(p);
    }

    @GetMapping("/clients/{clientId}/payments")
    List<PaymentOut> list(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return payments.findAllByClientIdOrderByPaidOnDescIdDesc(clientId).stream().map(PaymentOut::of).toList();
    }

    @PostMapping("/clients/{clientId}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    PaymentOut create(@PathVariable Long clientId, @Valid @RequestBody PaymentIn in) {
        var c = clients.getOwned(current.id(), clientId);
        var p = new Payment();
        p.setTherapistId(current.id());
        p.setClientId(clientId);
        p.setAmount(in.amount());
        p.setCurrency(in.currency() == null || in.currency().isBlank() ? c.getCurrency() : in.currency());
        p.setMethod(in.method() == null ? "" : in.method());
        p.setPaidOn(in.paidOn() == null ? settings.today(current.get()) : in.paidOn());
        p.setNote(in.note() == null ? "" : in.note());
        if (in.sessionId() != null) {
            var s = sessions.findByIdAndTherapistId(in.sessionId(), current.id()).orElseThrow(() -> ApiException.notFound("session"));
            if (!s.getClientId().equals(clientId)) throw ApiException.unprocessable("session belongs to another client");
            p.setSessionId(s.getId());
            s.setPaidAt(Instant.now());
            if (s.getFee() == null) s.setFee(in.amount());
            sessions.save(s);
        }
        return PaymentOut.of(payments.save(p));
    }

    @DeleteMapping("/payments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id) {
        var p = payments.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("payment"));
        if (p.getSessionId() != null) {
            sessions.findById(p.getSessionId()).ifPresent(s -> { s.setPaidAt(null); sessions.save(s); });
        }
        payments.delete(p);
    }

    /**
     * Summary of the month: received, unpaid sessions, broken down by client.
     *
     * Every figure here is money in one named currency. A payment carries its own and a session takes
     * the client's, so adding them all into one `received` produced a number that was not money in any
     * currency at all for a practice that sees people in two — with nothing in the payload saying so.
     * The practice's own currency is the headline; anything else is in `by_currency` beside it.
     *
     * The names come back in one query. This read used to issue one `findById` per unpaid session and
     * another per paying client — about a hundred and ninety single-row selects for a practice of
     * forty — against the rule that a list summary is an aggregate over the whole list.
     */
    @GetMapping("/billing/summary")
    Map<String, Object> summary(@RequestParam(required = false) String month) {
        YearMonth ym;
        try {
            ym = month == null || month.isBlank() ? YearMonth.now() : YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            throw ApiException.unprocessable("month");
        }
        Long tid = current.id();
        var rows = payments.findAllByTherapistIdAndPaidOnBetweenOrderByPaidOnDesc(tid, ym.atDay(1), ym.atEndOfMonth());
        var open = sessions.findAllByTherapistIdAndFeeIsNotNullAndPaidAtIsNullOrderByHeldOnDesc(tid);

        var ids = new java.util.LinkedHashSet<Long>();
        rows.forEach(p -> ids.add(p.getClientId()));
        open.forEach(s -> ids.add(s.getClientId()));
        var named = new java.util.HashMap<Long, app.lyra.kabinet.client.Client>();
        clientRepo.findAllById(ids).forEach(c -> named.put(c.getId(), c));
        // `getOrDefault` hands back null for a key that is present *with* a null value, and
        // `String.valueOf(null)` is the four-letter word "null" — which then labelled the money on screen
        Object stored = settings.read(current.get()).get("currency");
        String home = stored == null || String.valueOf(stored).isBlank() ? "UAH" : String.valueOf(stored);
        java.util.function.Function<Long, String> name = id -> named.containsKey(id) ? named.get(id).getName() : "";
        java.util.function.Function<Long, String> money = id -> named.containsKey(id) ? named.get(id).getCurrency() : home;

        var received = new LinkedHashMap<String, BigDecimal>();
        rows.forEach(p -> received.merge(p.getCurrency(), p.getAmount(), BigDecimal::add));
        var owed = new LinkedHashMap<String, BigDecimal>();
        open.forEach(s -> owed.merge(money.apply(s.getClientId()), s.getFee(), BigDecimal::add));

        var byClient = new LinkedHashMap<Long, BigDecimal>();
        rows.forEach(p -> byClient.merge(p.getClientId(), p.getAmount(), BigDecimal::add));

        var out = new LinkedHashMap<String, Object>();
        out.put("month", ym.toString());
        // `received` is the month's; what is owed has no month — an unpaid session from March is still
        // unpaid in September. The payload says so instead of leaving the reader to assume the key above
        // covers everything under it, and the list is capped so a practice years in does not ship
        // thousands of rows to draw a figure.
        out.put("outstanding_scope", "all_time");
        out.put("currency", home);
        out.put("received", received.getOrDefault(home, BigDecimal.ZERO));
        out.put("payments_count", rows.size());
        out.put("outstanding", owed.getOrDefault(home, BigDecimal.ZERO));
        var currencies = new java.util.LinkedHashSet<String>();
        currencies.addAll(received.keySet());
        currencies.addAll(owed.keySet());
        out.put("by_currency", currencies.stream().map(cur -> Map.<String, Object>of(
                "currency", cur,
                "received", received.getOrDefault(cur, BigDecimal.ZERO),
                "outstanding", owed.getOrDefault(cur, BigDecimal.ZERO))).toList());
        out.put("unpaid_sessions", open.stream().limit(200)
                .map(s -> Map.<String, Object>of("session_id", s.getId(), "client_id", s.getClientId(),
                        "client_name", name.apply(s.getClientId()), "currency", money.apply(s.getClientId()),
                        "held_on", s.getHeldOn(), "fee", s.getFee()))
                .toList());
        out.put("by_client", byClient.entrySet().stream().map(e -> Map.<String, Object>of(
                "client_id", e.getKey(), "client_name", name.apply(e.getKey()),
                "currency", money.apply(e.getKey()), "amount", e.getValue())).toList());
        out.put("payments", rows.stream().map(PaymentOut::of).toList());
        return out;
    }
}
