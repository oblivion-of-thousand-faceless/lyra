package app.lyra.kabinet.appointment;

import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.settings.SettingsService;
import app.lyra.kabinet.therapist.Therapist;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * The client's side of the schedule.
 *
 * The rules come from one place, Jane's model, because policy is what makes this usable rather than
 * decorative: the practice sets a window (24 hours to a week); inside it the client moves or cancels
 * the meeting themselves; outside it the same control becomes a request the therapist answers. A
 * practice can switch self-service off entirely, and then there are only requests.
 *
 * The deadline is frozen on the appointment when it is made or moved, never recomputed from the
 * current setting — otherwise widening the policy would silently move a date a client had been shown.
 */
@Service
@Transactional
public class ScheduleService {
    /** How much of the past a client sees: enough to recognise the work, not a lifetime of records. */
    private static final int PAST = 20;
    /** How far ahead a client may propose. Beyond a year it is not a session, it is a typo. */
    private static final Duration AHEAD = Duration.ofDays(365);

    public record Policy(boolean selfChange, int windowHours) {}

    private final AppointmentRepository appointments;
    private final ChangeRequestRepository requests;
    private final SessionPackageRepository packages;
    private final SettingsService settings;
    private final app.lyra.kabinet.therapist.TherapistRepository therapists;

    public ScheduleService(AppointmentRepository appointments, ChangeRequestRepository requests,
                           SessionPackageRepository packages, SettingsService settings,
                           app.lyra.kabinet.therapist.TherapistRepository therapists) {
        this.appointments = appointments;
        this.requests = requests;
        this.packages = packages;
        this.settings = settings;
        this.therapists = therapists;
    }

    /** The practice's own zone. Everything placed by the clock is placed in it, never in UTC. */
    public java.time.ZoneId zoneOf(Therapist t) {
        try {
            return java.time.ZoneId.of(String.valueOf(settings.read(t).getOrDefault("timezone", "Europe/Kyiv")));
        } catch (Exception e) {
            return java.time.ZoneId.of("Europe/Kyiv");
        }
    }

    public Policy policy(Therapist t) {
        var prefs = settings.read(t);
        boolean self = !Boolean.FALSE.equals(prefs.get("portal_self_change"));
        int hours = prefs.get("portal_change_window_hours") instanceof Number n ? n.intValue() : 24;
        return new Policy(self, Math.min(168, Math.max(24, hours)));
    }

    /** Stamp the deadline the client will be shown. Called whenever a meeting is made or moved. */
    public void freeze(Appointment a, Policy p) {
        a.setSelfChangeUntil(p.selfChange() ? a.getStartsAt().minus(Duration.ofHours(p.windowHours())) : null);
    }

    /**
     * True while the client may still act on this meeting without asking.
     *
     * A meeting made before the practice had a policy carries no stamp; the deadline is then derived
     * for the answer and nothing is written. Reading used to stamp and save, which meant a plain GET
     * of the portal wrote to a versioned row — and nine of ten concurrent loads answered 500.
     */
    public boolean open(Appointment a, Policy p, Instant now) {
        Instant until = deadline(a, p);
        return until != null && now.isBefore(until);
    }

    public Instant deadline(Appointment a, Policy p) {
        if (!p.selfChange()) return null;
        return a.getSelfChangeUntil() != null ? a.getSelfChangeUntil() : a.getStartsAt().minus(Duration.ofHours(p.windowHours()));
    }

    // ------------------------------------------------------------------ reading

    public Map<String, Object> forPortal(Long clientId, Therapist therapist, Instant now) {
        var policy = policy(therapist);
        var all = appointments.findAllByClientIdOrderByStartsAtDesc(clientId);
        var upcoming = new ArrayList<Appointment>();
        var past = new ArrayList<Appointment>();
        for (var a : all) {
            if ("planned".equals(a.getStatus()) && !a.getStartsAt().isBefore(now)) upcoming.add(a); else past.add(a);
        }
        Collections.reverse(upcoming);

        var pending = requests.findAllByAppointmentIdInAndStatus(
                upcoming.stream().map(Appointment::getId).toList(), "pending");
        var byAppointment = new HashMap<Long, ChangeRequest>();
        pending.forEach(r -> byAppointment.put(r.getAppointmentId(), r));

        var out = new LinkedHashMap<String, Object>();
        out.put("self_change", policy.selfChange());
        out.put("window_hours", policy.windowHours());
        out.put("upcoming", upcoming.stream().map(a -> row(a, policy, byAppointment.get(a.getId()), now)).toList());
        out.put("past", past.stream().limit(PAST).map(a -> row(a, policy, null, now)).toList());
        out.put("packages", packages.findAllByClientIdOrderByCreatedAtDesc(clientId).stream()
                .map(this::packageRow).toList());
        return out;
    }

    private Map<String, Object> row(Appointment a, Policy p, ChangeRequest pending, Instant now) {
        var m = new LinkedHashMap<String, Object>();
        m.put("id", a.getId());
        m.put("starts_at", a.getStartsAt());
        m.put("ends_at", a.getEndsAt());
        m.put("status", a.getStatus());
        m.put("kind", a.getKind());
        m.put("location", a.getLocation());
        m.put("self_change_until", deadline(a, p));
        m.put("can_change", open(a, p, now));
        if (pending != null) {
            m.put("request", Map.of(
                    "id", pending.getId(), "kind", pending.getKind(),
                    "proposed_at", pending.getProposedAt() == null ? "" : pending.getProposedAt(),
                    "note", pending.getNote()));
        }
        return m;
    }

    private Map<String, Object> packageRow(SessionPackage p) {
        int used = appointments.countUsedInPackage(p.getId());
        var m = new LinkedHashMap<String, Object>();
        m.put("id", p.getId());
        m.put("total", p.getTotal());
        // counted, never stored: a package is paid before the sessions exist
        m.put("used", used);
        m.put("left", Math.max(0, p.getTotal() - used));
        m.put("note", p.getNote());
        m.put("expires_on", p.getExpiresOn());
        m.put("created_at", p.getCreatedAt());
        return m;
    }

    // ------------------------------------------------------------------ writing

    /**
     * Is this proposal the client undoing their own last move of this meeting? Exactly: the meeting sits
     * where that move put it, and the hour asked for is the one it was taken from.
     */
    private boolean undoesOwnMove(Appointment a, Instant proposedAt, Instant now) {
        return requests.findFirstByAppointmentIdAndSelfServiceTrueOrderByCreatedAtDesc(a.getId())
                .filter(r -> "reschedule".equals(r.getKind()))
                .filter(r -> a.getStartsAt().equals(r.getProposedAt()))
                .filter(r -> proposedAt.equals(r.getSeenStartsAt()))
                // and only just now. Without this the exemption was a standing licence: the way back never
                // expired, so weeks later — after the practice had changed its working days — a client
                // could still put a meeting onto a day it no longer works. Worse, it composed into a
                // loop: Sat→Mon (a working hour), Mon→Sat (undo), Sat→Mon, … sixty times an hour, each
                // one a row in the therapist's trail, parking the meeting outside working hours at will.
                // An undo is a way back from something just done; UNDO_WINDOW is the eight seconds the
                // strip is on screen, with slack for a slow request.
                .filter(r -> r.getCreatedAt() != null && r.getCreatedAt().isAfter(now.minus(UNDO_WINDOW)))
                .isPresent();
    }

    /**
     * Inside the window the client acts; outside it the same tap becomes a request.
     *
     * Everything a client may do to a therapist's calendar is bounded here, because the portal has no
     * password and a link is the whole credential. A review moved a meeting to the year 2926, onto an
     * hour another client already had, and cancelled one for a client whose work had ended — all of it
     * accepted silently.
     */
    public Map<String, Object> clientChange(Appointment a, Therapist therapist, boolean clientClosed, String kind,
                                            Instant proposedAt, Instant seen, String note, Instant now) {
        if (!"planned".equals(a.getStatus())) throw ApiException.unprocessable("appointment is not planned");
        if (a.getStartsAt().isBefore(now)) throw ApiException.unprocessable("appointment is in the past");
        if (clientClosed) throw ApiException.unprocessable("the work is closed");
        if (!"reschedule".equals(kind) && !"cancel".equals(kind)) throw ApiException.unprocessable("kind");
        if ("reschedule".equals(kind)) {
            if (proposedAt == null) throw ApiException.unprocessable("proposed_at");
            if (proposedAt.isBefore(now)) throw ApiException.unprocessable("proposed_at: in the past");
            if (proposedAt.isAfter(now.plus(AHEAD))) throw ApiException.unprocessable("proposed_at: too far ahead");
            // The free-hours list was advisory: without this a client could put themselves at 03:00 on
            // a Sunday, and the practice's working days and hours meant nothing.
            //
            // Putting a meeting *back* is exempt, and has to be. A practice whose `work_days` say
            // Mon-Fri while a client's whole series is on Saturdays — the shipped demo — refused every
            // undo of a move that client had just made: the strip said «Повернути», the meeting stayed
            // where it had been dragged, and neither side was told. An hour the meeting already
            // occupied is not an hour the working-day rule gets a say about.
            if (!withinWorkingHours(therapist, a, proposedAt) && !undoesOwnMove(a, proposedAt, now)) {
                throw ApiException.unprocessable("proposed_at: outside working hours");
            }
        }
        // the client was looking at a meeting that has since moved: answering about the new one would
        // be answering a question nobody asked. The time they saw is required, not optional — when it
        // was optional the whole check could be defeated by leaving one key out of the request.
        if (seen == null || !seen.equals(a.getStartsAt())) {
            throw new ApiException(HttpStatus.CONFLICT, "appointment has moved");
        }

        var policy = policy(therapist);
        if (open(a, policy, now)) {
            // everything from here to the save is one decision about one calendar: taken in order, or
            // two clients read the same empty hour and both fill it
            therapists.lockForSchedule(a.getTherapistId());
            if ("reschedule".equals(kind) && busy(a, proposedAt)) {
                throw new ApiException(HttpStatus.CONFLICT, "that hour is taken");
            }
            if ("cancel".equals(kind)) {
                a.setStatus("cancelled");
            } else {
                long minutes = Duration.between(a.getStartsAt(), a.getEndsAt()).toMinutes();
                a.setStartsAt(proposedAt);
                a.setEndsAt(proposedAt.plus(Duration.ofMinutes(minutes)));
                freeze(a, policy);
            }
            appointments.save(a);
            // a question already waiting about this meeting has just been answered by the calendar
            // itself: leaving it pending put a request against a cancelled hour in the therapist's
            // queue, where accepting it answered 422 and nobody could tell them why
            staleFor(java.util.List.of(a.getId()));
            // recorded, not silent: a change to next Tuesday is invisible on a day screen that shows
            // today, and the therapist's calendar must not move under them without a word
            var done = new ChangeRequest();
            done.setTherapistId(a.getTherapistId());
            done.setClientId(a.getClientId());
            done.setAppointmentId(a.getId());
            done.setKind(kind);
            done.setProposedAt(proposedAt);
            done.setSeenStartsAt(seen);
            done.setNote(note == null ? "" : note.strip());
            done.setStatus("accepted");
            done.setSelfService(true);
            done.setDecidedAt(now);
            requests.save(done);
            return Map.of("done", true, "status", a.getStatus(), "starts_at", a.getStartsAt());
        }

        // a second tap must not make a second request: the one already waiting is returned as it is
        var existing = requests.findByAppointmentIdAndStatus(a.getId(), "pending").orElse(null);
        if (existing != null) return Map.of("done", false, "request_id", existing.getId(), "kind", existing.getKind());

        var r = new ChangeRequest();
        r.setTherapistId(a.getTherapistId());
        r.setClientId(a.getClientId());
        r.setAppointmentId(a.getId());
        r.setKind(kind);
        r.setProposedAt(proposedAt);
        r.setSeenStartsAt(a.getStartsAt());
        r.setNote(note == null ? "" : note.strip());
        // the *returned* row carries the id. A @Version field makes Spring Data treat a new entity as
        // detached — it merges instead of persisting, and the instance we are holding never learns its
        // own id, which came back to the client as a null `request_id`
        var saved = requests.save(r);
        return Map.of("done", false, "request_id", saved.getId(), "kind", kind);
    }

    /**
     * When the therapist is free.
     *
     * Without this a client proposing a new time is guessing into a void, and the therapist answers
     * "no, not then" by hand — which is the same message they were already writing, only with more
     * steps. The practice's own working hours and days come from its settings; anything already
     * planned is removed. Nothing about *why* an hour is taken ever leaves the building: a busy hour
     * is simply absent from the list.
     */
    /** How long a way back stays open: the eight seconds the portal shows «Повернути», plus slack. */
    private static final Duration UNDO_WINDOW = Duration.ofSeconds(60);

    /** A day's worth of offers is a screenful; three weeks of them is still only a few kilobytes. */
    private static final int MAX_PER_DAY = 24;
    private static final int MAX_SLOTS = 400;

    public List<Instant> freeSlots(Therapist therapist, Long clientId, int days, Instant now) {
        var prefs = settings.read(therapist);
        var zone = java.time.ZoneId.of(String.valueOf(prefs.getOrDefault("timezone", "Europe/Kyiv")));
        var open = java.time.LocalTime.parse(String.valueOf(prefs.getOrDefault("work_start", "09:00")));
        var close = java.time.LocalTime.parse(String.valueOf(prefs.getOrDefault("work_end", "19:00")));
        int minutes = prefs.get("default_session_min") instanceof Number n ? n.intValue() : 50;
        var workDays = new HashSet<Integer>();
        if (prefs.get("work_days") instanceof List<?> raw) {
            raw.forEach(v -> { if (v instanceof Number n) workDays.add(n.intValue()); });
        }
        if (workDays.isEmpty()) workDays.addAll(List.of(1, 2, 3, 4, 5));

        Instant from = now;
        Instant to = now.plus(Duration.ofDays(days));
        var taken = appointments.findAllByTherapistIdAndStartsAtBetweenOrderByStartsAt(therapist.getId(), from, to)
                .stream().filter(a -> "planned".equals(a.getStatus())).toList();

        // A ceiling of forty hours *in total* meant two working days: the list ran out before the
        // meeting being moved, so "later" — the commonest thing anybody asks for — could not be
        // expressed at all. The ceiling belongs to the day, not to the three weeks.
        var out = new ArrayList<Instant>();
        var day = now.atZone(zone).toLocalDate();
        for (int d = 0; d < days && out.size() < MAX_SLOTS; d++, day = day.plusDays(1)) {
            if (!workDays.contains(day.getDayOfWeek().getValue())) continue;
            int onThisDay = 0;
            for (var at = day.atTime(open); !at.plusMinutes(minutes).isAfter(day.atTime(close)); at = at.plusMinutes(30)) {
                var start = at.atZone(zone).toInstant();
                var end = start.plus(Duration.ofMinutes(minutes));
                // an hour that has already begun is not an offer, and neither is one already booked
                if (start.isBefore(now.plus(Duration.ofHours(2)))) continue;
                boolean clash = taken.stream().anyMatch(a -> a.getStartsAt().isBefore(end) && start.isBefore(a.getEndsAt()));
                if (!clash) { out.add(start); onThisDay++; }
                if (onThisDay >= MAX_PER_DAY || out.size() >= MAX_SLOTS) break;
            }
        }
        return out;
    }

    /** Is this an hour the practice actually works, for a meeting of this length? */
    public boolean withinWorkingHours(Therapist therapist, Appointment a, Instant at) {
        var prefs = settings.read(therapist);
        var zone = java.time.ZoneId.of(String.valueOf(prefs.getOrDefault("timezone", "Europe/Kyiv")));
        var open = java.time.LocalTime.parse(String.valueOf(prefs.getOrDefault("work_start", "09:00")));
        var close = java.time.LocalTime.parse(String.valueOf(prefs.getOrDefault("work_end", "19:00")));
        var workDays = new HashSet<Integer>();
        if (prefs.get("work_days") instanceof List<?> raw) {
            raw.forEach(v -> { if (v instanceof Number n) workDays.add(n.intValue()); });
        }
        if (workDays.isEmpty()) workDays.addAll(List.of(1, 2, 3, 4, 5));

        var local = at.atZone(zone);
        if (!workDays.contains(local.getDayOfWeek().getValue())) return false;
        long minutes = Duration.between(a.getStartsAt(), a.getEndsAt()).toMinutes();
        var start = local.toLocalTime();
        var end = start.plusMinutes(minutes);
        return !start.isBefore(open) && !end.isAfter(close) && end.isAfter(start);
    }

    /** Would this hour collide with something the therapist already has? */
    private boolean busy(Appointment moving, Instant from) {
        long minutes = Duration.between(moving.getStartsAt(), moving.getEndsAt()).toMinutes();
        Instant to = from.plus(Duration.ofMinutes(minutes));
        // widened by the longest session the product allows, so an overlap can never fall outside it;
        // tying it to the cap rather than to a round number keeps the two in step
        var widest = Duration.ofMinutes(AppointmentDtos.MAX_MINUTES);
        return appointments.findAllByTherapistIdAndStartsAtBetweenOrderByStartsAt(
                        moving.getTherapistId(), from.minus(widest), to.plus(widest))
                .stream()
                .filter(x -> !x.getId().equals(moving.getId()))
                .filter(x -> "planned".equals(x.getStatus()))
                .anyMatch(x -> x.getStartsAt().isBefore(to) && from.isBefore(x.getEndsAt()));
    }

    /** The therapist's answer. A request built against a meeting that has moved since is refused. */
    public ChangeRequest decide(ChangeRequest r, Appointment a, boolean accept, Therapist therapist) {
        // the lock is taken before the first question, not inside the accepting branch: a decline used
        // to take none at all, so an accept and a decline could run through each other and both commit.
        // Everything below this line reads a calendar that nobody else can move until we are done, and
        // the request's own @Version answers the caller whose copy went stale while it waited.
        therapists.lockForSchedule(a.getTherapistId());
        if (!"pending".equals(r.getStatus())) throw ApiException.unprocessable("already decided");
        if (accept) {
            if (!"planned".equals(a.getStatus())) throw ApiException.unprocessable("appointment is not planned");
            if ("reschedule".equals(r.getKind()) && r.getProposedAt().isBefore(Instant.now())) {
                throw ApiException.unprocessable("the proposed time has passed");
            }
            if (!r.getSeenStartsAt().equals(a.getStartsAt())) {
                r.setStatus("stale");
                r.setDecidedAt(Instant.now());
                requests.save(r);
                throw new ApiException(HttpStatus.CONFLICT, "appointment has moved since the request");
            }
            if ("cancel".equals(r.getKind())) {
                a.setStatus("cancelled");
            } else {
                long minutes = Duration.between(a.getStartsAt(), a.getEndsAt()).toMinutes();
                a.setStartsAt(r.getProposedAt());
                a.setEndsAt(r.getProposedAt().plus(Duration.ofMinutes(minutes)));
                freeze(a, policy(therapist));
            }
            appointments.save(a);
        }
        r.setStatus(accept ? "accepted" : "declined");
        r.setDecidedAt(Instant.now());
        return requests.save(r);
    }

    /**
     * A meeting that actually happened draws from the block the client paid for. Done here rather than
     * by hand, because the alternative is a therapist remembering to tick a box and a client watching a
     * counter that never moves. The oldest block with room left goes first, and one that has run out is
     * skipped rather than overdrawn.
     */
    public void drawFromPackage(Appointment a) {
        if (a.getSessionPackageId() != null) return;
        if (!"held".equals(a.getStatus()) && !"no_show".equals(a.getStatus())) return;
        var today = java.time.LocalDate.now();
        packages.findAllByClientIdOrderByCreatedAtDesc(a.getClientId()).reversed().stream()
                .filter(p -> p.getExpiresOn() == null || !p.getExpiresOn().isBefore(today))
                .filter(p -> appointments.countUsedInPackage(p.getId()) < p.getTotal())
                .findFirst()
                .ifPresent(p -> a.setSessionPackageId(p.getId()));
    }

    /** The client taking their own ask back, before anybody has answered it. */
    public void withdraw(Long requestId, Long clientId) {
        var r = requests.findById(requestId)
                .filter(x -> x.getClientId().equals(clientId))
                .filter(x -> "pending".equals(x.getStatus()))
                .orElseThrow(() -> ApiException.notFound("request"));
        requests.delete(r);
    }

    /** Deleting a series would take its pending requests with it; they are closed first, not dropped. */
    public void staleFor(Collection<Long> appointmentIds) {
        var now = Instant.now();
        requests.findAllByAppointmentIdInAndStatus(appointmentIds, "pending").forEach(r -> {
            r.setStatus("stale");
            r.setDecidedAt(now);
            requests.save(r);
        });
    }
}
