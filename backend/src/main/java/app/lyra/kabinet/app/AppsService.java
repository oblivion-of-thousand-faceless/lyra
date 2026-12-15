package app.lyra.kabinet.app;

import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.config.AppProperties;
import app.lyra.kabinet.config.AppProperties.ExternalApp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Talking to the external mini-apps (research 7). LYRA is the hub:
 * it asks the app for a space for the client, keeps the link, pulls a short status
 * and knows how to revoke access. Notes and protocols never go outside —
 * the only thing that goes outside is what concerns the program itself.
 *
 * <p><b>Nothing in this class opens a transaction.</b> Almost every method here waits on another
 * process, and a transaction held across that wait is a pooled connection held for up to six seconds
 * per call. It used to be the other way round — transactional by default, with fourteen methods
 * opting out one by one — which meant the fifteenth, written in a hurry, would hold a connection
 * without anybody deciding it should: `pushMood` did. Each repository call is its own transaction,
 * and no method here needs two writes to stand or fall together.
 */
@Service
public class AppsService {
    private static final Logger log = LoggerFactory.getLogger(AppsService.class);
    /** We refresh the status no more than once every five minutes: a client's card gets opened often. */
    private static final Duration FRESH = Duration.ofMinutes(5);
    /**
     * How long a revoked connection stays the client's own: the portal shows it, and the proxy serves it.
     * One number for both sides — it travels to the app with the revocation, so the two cannot disagree.
     */
    public Duration grace() { return Duration.ofDays(props.graceDays()); }

    public record AppOut(String code, String name, String summary, boolean ready, boolean connected,
                         Long linkId, String url, Instant connectedAt, Instant revokedAt,
                         boolean reopenable, Map<String, Object> progress,
                         /** What the app says about itself; null for an app that has no manifest yet. */
                         Map<String, Object> manifest) {}

    /** A manifest and when it was read. `manifest` is null when the app had none to give. */
    private record Known(Map<String, Object> manifest, Instant at) {}
    private static final Duration MANIFEST_FRESH = Duration.ofMinutes(10);
    /** An app that did not answer is not asked again for a minute: a card must not wait six seconds each time. */
    private static final Duration MANIFEST_RETRY = Duration.ofMinutes(1);
    private final java.util.concurrent.ConcurrentHashMap<String, Known> manifests = new java.util.concurrent.ConcurrentHashMap<>();

    private final AppProperties props;
    private final ClientAppRepository repo;
    private final Json json;
    // HTTP/1.1 explicitly: by default the client tries to upgrade the connection to HTTP/2,
    // and uvicorn (h11) answers such an upgrade with a 400 — which makes the app look unreachable
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(5)).build();
    /**
     * Where a fact that nobody is waiting for is delivered from.
     *
     * Bounded and discarding on purpose: if the app is down, the queue must not grow without limit and
     * must not become the reason a person's check-in is slow. A mood that misses its window is one
     * point on one attribute — the check-in itself is already saved, and the next one will arrive.
     */
    private final java.util.concurrent.ThreadPoolExecutor outbound = new java.util.concurrent.ThreadPoolExecutor(
            1, 2, 60, java.util.concurrent.TimeUnit.SECONDS,
            new java.util.concurrent.ArrayBlockingQueue<>(256),
            r -> { var t = new Thread(r, "apps-outbound"); t.setDaemon(true); return t; },
            new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());

    public AppsService(AppProperties props, ClientAppRepository repo, Json json) {
        this.props = props; this.repo = repo; this.json = json;
    }

    public Optional<ExternalApp> app(String code) {
        return props.appList().stream().filter(a -> a.code().equals(code)).findFirst();
    }

    public ExternalApp required(String code) {
        return app(code).orElseThrow(() -> ApiException.notFound("app"));
    }

    /**
     * What the app says about itself — its rights, its setup form, what it accepts.
     *
     * This is what lets a second app arrive without a line of LYRA changing: the dialogs and cards
     * are drawn from here, not from what somebody knew about the first app when they wrote them.
     * Cached, because it changes when the app is deployed and is read whenever a card is opened.
     */
    public Map<String, Object> manifest(ExternalApp a) {
        if (!a.ready()) return null;
        var fresh = manifests.get(a.code());
        if (fresh != null && fresh.at().plus(fresh.manifest() == null ? MANIFEST_RETRY : MANIFEST_FRESH).isAfter(Instant.now())) return fresh.manifest();
        // one question at a time per app: twenty cards opened while the app is down are one six-second
        // wait and nineteen answers from the cache, not twenty waits
        synchronized (a.code().intern()) { return readManifest(a); }
    }

    private Map<String, Object> readManifest(ExternalApp a) {
        var known = manifests.get(a.code());
        var now = Instant.now();
        if (known != null && known.at().plus(known.manifest() == null ? MANIFEST_RETRY : MANIFEST_FRESH).isAfter(now)) {
            return known.manifest();
        }
        var res = ask(a, "GET", "/api/manifest", null);
        Map<String, Object> read = res.ok() ? json.read(res.body(), Json.MAP, null) : null;
        // an app that stopped answering keeps the manifest it last gave: the form it describes has not changed
        if (read == null && known != null && known.manifest() != null && !res.gone()) read = known.manifest();
        manifests.put(a.code(), new Known(read, now));
        return read;
    }

    /** What is already known, without going anywhere: the portal's read path never waits on an app. */
    Map<String, Object> knownManifest(String code) {
        var known = manifests.get(code);
        return known == null ? null : known.manifest();
    }

    /**
     * The client kept their space. Noted here at the moment it happens — the portal proxy sees the
     * app's own «keep» call go through — rather than learned later by polling, because the very next
     * thing that person does is open the tab again.
     */
    public void noteKept(ClientApp link) {
        repo.markKept(link.getId(), Instant.now());
    }

    /**
     * The path, inside the app, by which a client keeps their space. Asked of the app if it is not
     * known yet: after a restart nothing has read the manifest, and a «keep» that passed unnoticed then
     * was never noticed at all.
     */
    String keepPath(ExternalApp a) {
        var m = manifest(a);
        return m != null && m.get("keep") instanceof String path && !path.isBlank() ? path : null;
    }

    /** Whether the app asked to be told about this. An app with no manifest predates the question, and is told. */
    boolean accepts(ExternalApp a, String what) {
        var m = manifest(a);
        if (m == null) return true;
        return m.get("accepts") instanceof List<?> list && list.contains(what);
    }

    /**
     * The app catalogue for a single client: what exists, what is connected, how far along they are.
     *
     * Carries the same `NOT_SUPPORTED` as the overload it delegates to. Without it the class-level
     * `@Transactional` applied here, and the delegation is a self-invocation, so the proxy never saw the
     * annotation on the other side: the first caller to pass `refresh = true` through this door would get
     * exactly the held connection the other overload exists to avoid.
     */
    public List<AppOut> forClient(Long clientId, boolean refresh) {
        return forClient(clientId, refresh, false);
    }

    /**
     * force — ask the app even when the status is still fresh (the "Refresh" button).
     *
     * Deliberately outside a transaction: `refresh` below goes out over the network with a six-second
     * timeout, and this is the read every client card makes. Holding a pooled connection for that long
     * is how a slow companion app took the practice down with it. The saves inside open their own.
     */
    public List<AppOut> forClient(Long clientId, boolean refresh, boolean force) {
        var live = new HashMap<String, ClientApp>();
        repo.findAllByClientIdAndRevokedAtIsNullOrderByCreatedAtAsc(clientId).forEach(l -> live.put(l.getAppCode(), l));
        var out = new ArrayList<AppOut>();
        for (var a : props.appList()) {
            var link = live.get(a.code());
            if (link != null && refresh) link = refresh(a, link, force);
            // a revoked connection does not disappear: access can be granted again, and the client
            // will carry on from the very same day for as long as the app keeps their space
            var past = link != null ? null
                    : repo.findFirstByClientIdAndAppCodeAndRevokedAtIsNotNullOrderByCreatedAtDesc(clientId, a.code()).orElse(null);
            var shown = link != null ? link : past;
            // deliberately never `link.getUrl()`: that address is `{app}/s/{token}`, the client's
            // one-time key to their own space. It was rendered as an href on the client's card, so a
            // therapist who pressed «Відкрити» put the token in their DOM, their history and every
            // screenshot of that screen — and the app set a year-long cookie that made them a signed-in
            // user of their client's private space. The portal has refused to hand this out since it
            // was written; the cabinet had no reason to be different. What the therapist may see is
            // `progress`, and that is the whole contract.
            out.add(new AppOut(a.code(), a.name(), a.summary(), a.ready(), link != null,
                    shown == null ? null : shown.getId(), "",
                    shown == null ? null : shown.getCreatedAt(), past == null ? null : past.getRevokedAt(),
                    past != null && a.ready() && !past.getSpace().isBlank() && past.getKeptAt() == null,
                    progressOf(shown),
                    manifest(a)));
        }
        return out;
    }

    /**
     * Connecting: the app creates a space for this client and returns a link.
     * If access was revoked at some point, we reopen that same space rather than a new one:
     * the client carries on with their progress instead of starting from a blank sheet.
     */
    public ClientApp connect(Long therapistId, Long clientId, String code, String clientName) {
        return connect(therapistId, clientId, code, clientName, null, null);
    }

    /**
     * capabilities — what the client may do inside the app; setup — what the therapist
     * prepares for them (for example, start the marathon right away). Both are the app's
     * vocabulary, so LYRA passes them through without interpreting.
     */
    public ClientApp connect(Long therapistId, Long clientId, String code, String clientName,
                             Map<String, Object> capabilities, Map<String, Object> setup) {
        return connect(therapistId, clientId, code, clientName, capabilities, setup, false);
    }

    /**
     * demonstration — a space a fabricated past may be written into.
     *
     * Only the demo seeder asks for this. It is not "temporary": the demonstration cabinet is meant
     * to stay until somebody reseeds it, and the app collects only what was asked for as temporary.
     */
    public ClientApp connect(Long therapistId, Long clientId, String code, String clientName,
                             Map<String, Object> capabilities, Map<String, Object> setup,
                             boolean demonstration) {
        var a = required(code);
        if (!a.ready()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "app is not configured");
        var existing = repo.findByClientIdAndAppCodeAndRevokedAtIsNull(clientId, code);
        if (existing.isPresent()) return existing.get();

        var past = repo.findFirstByClientIdAndAppCodeAndRevokedAtIsNotNullOrderByCreatedAtDesc(clientId, code).orElse(null);
        // A space the client kept is theirs: a new piece of work with a therapist is a new space, and the
        // kept one stays exactly as private as it became.
        if (past != null && !past.getSpace().isBlank() && past.getKeptAt() == null) {
            var res = ask(a, "POST", "/api/spaces/" + past.getSpace() + "/reopen", null);
            // The app's answer is what is known now. Keeping the old one left «grace · 2 дн.» on a live
            // connection until the next refresh — and its `grace_until` waiting for the next revocation.
            if (res.ok() && repo.markReopened(past.getId(), res.body(), Instant.now()) > 0) {
                return repo.findById(past.getId()).orElse(past);
            }
            if (res.ok() || res.status() == 409) {
                // the app says the client keeps it — they did that while we were not looking
                repo.markKept(past.getId(), Instant.now());
            } else if (!res.gone()) {
                // Only the app saying "that space is gone" lets a new one be made. This used to read a null
                // — which is also what a timeout, a restart or a 500 looks like — as "deleted", so an app
                // that was down for six seconds at the wrong moment cost a client everything they had done:
                // a blank space was created, the old one was orphaned, and nothing on either screen said so.
                throw new ApiException(HttpStatus.BAD_GATEWAY, "app is not answering");
            }
        }

        var payload = new LinkedHashMap<String, Object>();
        payload.put("label", clientName == null ? "" : clientName);
        if (demonstration) payload.put("kind", "demo");
        if (capabilities != null && !capabilities.isEmpty()) payload.put("capabilities", capabilities);
        if (setup != null && !setup.isEmpty()) payload.put("setup", setup);
        var res = call(a, "POST", "/api/spaces", json.write(payload));
        if (res == null) throw new ApiException(HttpStatus.BAD_GATEWAY, "app is not answering");
        var parsed = json.read(res, Json.MAP, Map.of());
        var link = new ClientApp();
        link.setTherapistId(therapistId);
        link.setClientId(clientId);
        link.setAppCode(code);
        link.setSpace(String.valueOf(parsed.getOrDefault("space", "")));
        // a 2xx with no space in it is not a connection: the row would point at nothing, for ever
        if (link.getSpace().isBlank()) throw new ApiException(HttpStatus.BAD_GATEWAY, "app gave no space");
        // The address the app hands back is `{app}/s/{token}` — the client's one-time key to their own
        // space. It was kept in this column for ever and read by nothing: the leak was closed at the
        // payload and left at rest, which is the half nobody looks at again.
        link.setUrl("");
        try {
            return repo.save(link);
        } catch (org.springframework.dao.DataIntegrityViolationException twice) {
            // Two connects at once: the other one won the row. The space just made for this one would
            // belong to nobody and be swept by nothing, so it is closed here, and the caller gets the
            // connection that exists — which is what they asked for.
            revokeSpace(a, link.getSpace());
            return repo.findByClientIdAndAppCodeAndRevokedAtIsNull(clientId, code).orElseThrow(() -> twice);
        }
    }

    /**
     * What the client sees in their own portal: the name, where to go and how much access is left.
     * The status comes from what is already known — in the portal we never go out over the network.
     */
    public List<Map<String, Object>> forPortal(Long clientId) {
        var out = new ArrayList<Map<String, Object>>();
        // the therapy has ended but the app has not: for the grace days the client still sees their
        // programme here, with the countdown — that is where they are told how to keep it
        // One row per app: the live connection if there is one, otherwise what they kept, otherwise what
        // they still have a few days of. Two rows with one code were two tabs with one name.
        var byCode = new LinkedHashMap<String, ClientApp>();
        for (var l : repo.findAllByClientIdOrderByCreatedAtAsc(clientId)) {
            if (!stillTheirs(l)) continue;
            var had = byCode.get(l.getAppCode());
            if (had == null || rank(l) >= rank(had)) byCode.put(l.getAppCode(), l);
        }
        var links = new ArrayList<>(byCode.values());
        for (var link : links) {
            var a = app(link.getAppCode()).orElse(null);
            if (a == null) continue;
            var row = new LinkedHashMap<String, Object>();
            row.put("code", a.code());
            row.put("name", a.name());
            row.put("tab", a.tabLabel());
            // the client's own words about it, not the therapist's catalogue line
            row.put("summary", a.clientSummary() == null || a.clientSummary().isBlank() ? a.summary() : a.clientSummary());
            // deliberately not `link.getUrl()`: that address carries the space token, and a token in an
            // href is a token in the DOM, in browser history and in every shared screenshot. The portal
            // opens the app through LYRA's own proxy, which signs a short-lived claim instead.
            row.put("url", "");
            var progress = link.getProgress() == null ? Map.<String, Object>of() : json.read(link.getProgress(), Json.MAP, Map.of());
            if (link.getRevokedAt() == null) {
                row.put("status", progress.getOrDefault("status", "active"));
                row.put("days_left", progress.get("days_left"));
            } else if (link.getKeptAt() != null) {
                row.put("status", "personal");
                row.put("days_left", null);
            } else {
                // counted from the day access was revoked: the portal must not wait for the app to be polled
                long left = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(APP_CALENDAR), graceUntil(link));
                row.put("status", "grace");
                row.put("days_left", Math.max(0, left));
            }
            var program = progress.get("program");
            if (program instanceof Map<?, ?> p && p.get("name") != null) {
                var run = new LinkedHashMap<String, Object>();
                run.put("name", p.get("name"));
                run.put("day", p.get("day"));
                run.put("length", p.get("length"));
                // what is left of today, so the card can say it in words rather than in a percentage
                if (p.get("today") instanceof Map<?, ?> d && d.get("required") instanceof Number req) {
                    Object had = d.get("done");
                    run.put("today", Map.of("done", had instanceof Number n ? n.intValue() : 0, "required", req.intValue()));
                }
                row.put("program", run);
            }
            // the same thing in the shape the app itself chose: a second app has no «program», and the
            // portal's card is drawn from this rather than from what LYRA knows about marathons
            var card = cardOf(progress.get("card"));
            if (card != null) row.put("card", card);
            out.add(row);
        }
        return out;
    }

    /** What is known of the work, with the one fact LYRA knows better than a stale answer: that it was kept. */
    private Map<String, Object> progressOf(ClientApp shown) {
        if (shown == null) return null;
        if (shown.getProgress() == null && shown.getKeptAt() == null) return null;
        var out = new LinkedHashMap<String, Object>(shown.getProgress() == null ? Map.of() : json.read(shown.getProgress(), Json.MAP, Map.of()));
        if (shown.getKeptAt() != null) { out.put("status", "personal"); out.put("days_left", null); }
        return out;
    }

    /**
     * An app's card, only if it is a card. What an app sends is drawn on the person's own day, and a
     * `step` with no label threw inside the render and took the whole of «Сьогодні» down with it.
     */
    static Map<String, Object> cardOf(Object raw) {
        if (!(raw instanceof Map<?, ?> card) || !(card.get("title") instanceof String title) || title.isBlank()) return null;
        var out = new LinkedHashMap<String, Object>();
        out.put("title", title);
        if (card.get("step") instanceof Map<?, ?> st && st.get("at") instanceof Number at && st.get("of") instanceof Number of
                && text(st.get("label")) != null) {
            out.put("step", Map.of("at", at, "of", of, "label", text(st.get("label"))));
        }
        if (card.get("today") instanceof Map<?, ?> td && td.get("done") instanceof Number done && td.get("required") instanceof Number req
                && text(td.get("label")) != null) {
            out.put("today", Map.of("done", done, "required", req, "label", text(td.get("label"))));
        }
        return out;
    }

    /** `{uk, en}` with both present, or nothing. */
    private static Map<String, Object> text(Object raw) {
        return raw instanceof Map<?, ?> t && t.get("uk") instanceof String uk && t.get("en") instanceof String en
                ? Map.of("uk", uk, "en", en) : null;
    }

    /**
     * Which of a client's spaces in one app is the one on screen: the live one; failing that, one whose
     * days are still running — it can only be kept while it is reachable, and a space kept earlier used to
     * stand in front of it until it locked, unseen; and only then what was kept before.
     */
    static int rank(ClientApp l) { return l.getRevokedAt() == null ? 2 : l.getKeptAt() == null ? 1 : 0; }

    /** Revoking: the client keeps the app for a few more days and can take the space over for themselves. */
    public void revoke(ClientApp link) {
        var a = app(link.getAppCode()).orElse(null);
        if (a != null && a.ready() && !link.getSpace().isBlank()) {
            var res = ask(a, "POST", "/api/spaces/" + link.getSpace() + "/revoke", json.write(Map.of("grace_days", props.graceDays())));
            // An app that did not hear the revocation has not started the client's days. LYRA used to write
            // it down anyway: the portal counted three days, the app showed no way to keep the space —
            // «keep» is refused on a space that is still active — and on the fourth day the tab was gone.
            // The therapist is told it did not go through, and presses it again.
            if (!res.ok() && !res.gone()) throw new ApiException(HttpStatus.BAD_GATEWAY, "app is not answering");
            if (res.ok()) {
                // the answer carries the new status only, so it is merged over what we knew:
                // during the grace days the client should still see which day of the programme they are on
                var merged = new LinkedHashMap<String, Object>(
                        link.getProgress() == null ? Map.of() : json.read(link.getProgress(), Json.MAP, Map.of()));
                merged.putAll(json.read(res.body(), Json.MAP, Map.of()));
                repo.writeProgress(link.getId(), json.write(merged), Instant.now());
                repo.markRevoked(link.getId(), Instant.now());
                // The app heard an earlier revocation whose answer never reached us, and the client has
                // kept the space since: said here, or the portal counts days down on a space they own.
                if ("personal".equals(merged.get("status"))) repo.markKept(link.getId(), Instant.now());
                return;
            }
            // the app says the space no longer exists: there are no days to give on nothing
            repo.writeProgress(link.getId(), json.write(Map.of("status", "gone")), Instant.now());
        }
        repo.markRevoked(link.getId(), Instant.now());
    }

    /** Change what the client may do in an app they already have. */
    public ClientApp setCapabilities(ClientApp link, Map<String, Object> capabilities) {
        var a = app(link.getAppCode()).orElseThrow(() -> ApiException.notFound("app"));
        if (!a.ready() || link.getSpace().isBlank()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "app is not configured");
        var res = call(a, "PATCH", "/api/spaces/" + link.getSpace() + "/capabilities", json.write(capabilities));
        if (res == null) throw new ApiException(HttpStatus.BAD_GATEWAY, "app is not answering");
        repo.writeProgress(link.getId(), res, Instant.now());
        return repo.findById(link.getId()).orElse(link);
    }

    /**
     * Undo a clean slate. Switching an area off and on again starts the client afresh there; if the
     * therapist did that by mistake, this brings back what the client had before.
     */
    public ClientApp restoreCapability(ClientApp link, String name) {
        var a = app(link.getAppCode()).orElseThrow(() -> ApiException.notFound("app"));
        if (!a.ready() || link.getSpace().isBlank()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "app is not configured");
        // the capability's name comes from the browser: a space or a slash in it would either throw out
        // of URI.create as a 500 or address a path nobody meant
        if (!name.matches("[a-z_]{1,40}")) throw ApiException.unprocessable("capability");
        var res = call(a, "POST", "/api/spaces/" + link.getSpace() + "/capabilities/" + name + "/restore", null);
        if (res == null) throw new ApiException(HttpStatus.BAD_GATEWAY, "app is not answering");
        repo.writeProgress(link.getId(), res, Instant.now());
        return repo.findById(link.getId()).orElse(link);
    }

    /** The program's status from the app — no more often than once every five minutes. */
    public ClientApp refresh(ExternalApp a, ClientApp link, boolean force) {
        if (!a.ready() || link.getSpace().isBlank()) return link;
        if (!force && link.getCheckedAt() != null && link.getCheckedAt().isAfter(Instant.now().minus(FRESH))) return link;
        var res = call(a, "GET", "/api/spaces/" + link.getSpace() + "/progress", null);
        if (res == null) repo.touch(link.getId(), Instant.now());
        else repo.writeProgress(link.getId(), res, Instant.now());
        return repo.findById(link.getId()).orElse(link);
    }

    /**
     * Connections closed lately and not kept, asked once more. The proxy sees a «keep» go through, but
     * not if LYRA was restarting at that moment or the app's manifest could not be read — and then the
     * grace days would run out on somebody who had chosen to stay.
     */
    public void reconcileKept(Instant deadline) {
        for (var link : repo.undecided(Instant.now().minus(grace()).minus(Duration.ofDays(2)), 100)) {
            if (Instant.now().isAfter(deadline)) return;     // the scheduler has one thread for this and the refresh
            var a = app(link.getAppCode()).orElse(null);
            if (a == null || !a.ready() || link.getSpace().isBlank()) continue;
            var res = ask(a, "GET", "/api/spaces/" + link.getSpace() + "/progress", null);
            repo.touch(link.getId(), Instant.now());     // asked: it goes to the back of the queue
            if (!res.ok()) continue;
            if ("personal".equals(json.read(res.body(), Json.MAP, Map.of()).get("status"))) repo.markKept(link.getId(), Instant.now());
        }
    }

    /**
     * The last day the client may still use a space whose access was closed — the app's own date when
     * it gave one, so the two countdowns are one countdown. LYRA used to count twenty-four-hour periods
     * from the moment of revocation while the app counted calendar days: the card said 3 where the app
     * said 2, and for the last hours of the last day the proxy answered 404 to somebody the app would
     * still have let in.
     */
    /**
     * Grace dates are read on the *app's* calendar, not the practice's. The app decides when a space
     * locks, by its own server's date; «today is the practice's» is a rule about what a therapist and a
     * client are shown as their day, and using it here would let LYRA close a door the app still holds
     * open. Both processes run on one host today, so this is the host's zone — named, so that the day
     * they are split there is one line to change.
     */
    static final java.time.ZoneId APP_CALENDAR = java.time.ZoneId.systemDefault();

    java.time.LocalDate graceUntil(ClientApp link) {
        if (link.getProgress() != null && json.read(link.getProgress(), Json.MAP, Map.of()).get("grace_until") instanceof String day) {
            try { return java.time.LocalDate.parse(day); } catch (Exception ignored) { /* fall through */ }
        }
        return java.time.LocalDate.ofInstant(link.getRevokedAt(), APP_CALENDAR).plusDays(props.graceDays());
    }

    /** Still the client's to use: kept for good, or inside the days they were given. */
    public boolean stillTheirs(ClientApp link) {
        if (link.getRevokedAt() == null || link.getKeptAt() != null) return true;
        // a space the app reported gone: a tab over it would be three days of a frame that cannot load,
        // standing in front of whatever the person really has
        if (link.getProgress() != null && "gone".equals(json.read(link.getProgress(), Json.MAP, Map.of()).get("status"))) return false;
        return !java.time.LocalDate.now(APP_CALENDAR).isAfter(graceUntil(link));
    }

    /**
     * A space that belongs to nobody — the therapist's own look at what a client would get.
     *
     * Deliberately not a `client_apps` row: it is not a client's, it must not appear on anybody's
     * card, and it must not outlive the session that asked for it. The demonstration history is the
     * point of it — an empty space shows a therapist nothing about what the app is like to use.
     */
    public String preview(ExternalApp a, String label, int days) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("label", label);
        // it says what it is: only a space made to be looked at may be given a fabricated past, and
        // only such a space is collected by the app when whoever opened it forgets to close it
        payload.put("kind", "demo");
        payload.put("ephemeral", true);
        payload.put("capabilities", Map.of("programs", true, "goals", true, "metrics", true));
        payload.put("setup", Map.of("start_program", true));
        var res = call(a, "POST", "/api/spaces", json.write(payload));
        if (res == null) throw new ApiException(HttpStatus.BAD_GATEWAY, "app is not answering");
        String space = String.valueOf(json.read(res, Json.MAP, Map.of()).getOrDefault("space", ""));
        if (space.isBlank()) throw new ApiException(HttpStatus.BAD_GATEWAY, "app gave no space");
        call(a, "POST", "/api/spaces/" + space + "/demo", json.write(Map.of("days", days)));
        return space;
    }

    /**
     * The therapist's own space in the app — the full product, with everything on, for the person who
     * paid for it. Made once and remembered; the app's own address is what they get, because their
     * space is not a client's: nothing to proxy, nothing to revoke, and the app signs them in itself.
     */
    public Map<String, String> ownSpace(ExternalApp a, Long therapistId, String label) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("label", label);
        payload.put("kind", "own");
        var res = call(a, "POST", "/api/spaces", json.write(payload));
        if (res == null) throw new ApiException(HttpStatus.BAD_GATEWAY, "app is not answering");
        var parsed = json.read(res, Json.MAP, Map.of());
        String space = String.valueOf(parsed.getOrDefault("space", "")), url = String.valueOf(parsed.getOrDefault("url", ""));
        if (space.isBlank() || url.isBlank()) throw new ApiException(HttpStatus.BAD_GATEWAY, "app gave no space");
        return Map.of("space", space, "url", url);
    }

    /** Closes a space we opened ourselves; the app's own life cycle collects it from there. */
    public void revokeSpace(ExternalApp a, String space) {
        call(a, "POST", "/api/spaces/" + space + "/revoke", null);
    }

    /** The areas a goal can go into, so the therapist has something to choose from. */
    public List<Map<String, Object>> areas(ClientApp link) {
        var a = required(link.getAppCode());
        if (!a.ready() || link.getSpace().isBlank()) return List.of();
        var res = call(a, "GET", "/api/spaces/" + link.getSpace() + "/spheres", null);
        if (res == null) return List.of();
        return json.read(res, Json.LIST_OF_MAP, List.of());
    }

    /**
     * A goal the therapist sets inside the client's app.
     *
     * An app a therapist cannot prescribe into is a link to a website. Everything they could write
     * until now was decided once, at the moment of connecting: the programme's length, its rest day,
     * one sentence of introduction. The app marks it as theirs, because a person is entitled to know
     * which of the things on their list somebody else chose for them.
     */
    public Map<String, Object> addGoal(ClientApp link, String title, String area, int priority) {
        var a = required(link.getAppCode());
        if (!a.ready() || link.getSpace().isBlank()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "app is not configured");
        var body = new LinkedHashMap<String, Object>();
        body.put("title", title);
        body.put("priority", priority);
        if (area != null && !area.isBlank()) body.put("sphere_key", area);
        var res = call(a, "POST", "/api/spaces/" + link.getSpace() + "/goals", json.write(body));
        if (res == null) throw new ApiException(HttpStatus.BAD_GATEWAY, "app is not answering");
        return json.read(res, Json.MAP, Map.of());
    }

    /**
     * The day's mood, sent into every app this client has.
     *
     * The only fact that travels this way, and it travels because the contract says who owns it: the
     * mood of a day is the portal's — the bottom of that scale is the single place in this product
     * where help is offered without being asked for — while the projection is the app's, and one of
     * its attributes is the average of those moods. Without this the app either keeps a second mood
     * scale that nobody is listening to, or prints «—» on that attribute forever.
     *
     * Runs after the check-in has been committed and on a thread of its own: a client tapping a number
     * must not wait six seconds for another process, and must not lose the check-in if it is down.
     */
    public void laterPushMood(Long clientId, java.time.LocalDate day, Integer mood) {
        Runnable send = () -> {
            try { pushMood(clientId, day, mood); }
            catch (Exception e) { log.warn("mood not delivered for client {}: {}", clientId, e.toString()); }
        };
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCommit() { outbound.execute(send); }
                    });
        } else {
            outbound.execute(send);
        }
    }

    public void pushMood(Long clientId, java.time.LocalDate day, Integer mood) {
        for (var link : repo.findAllByClientIdAndRevokedAtIsNullOrderByCreatedAtAsc(clientId)) {
            var a = app(link.getAppCode()).orElse(null);
            if (a == null || !a.ready() || link.getSpace().isBlank()) continue;
            // only an app that asked for it: the mood is the client's, and «every connected app» is not
            // a list of who should have it
            if (!accepts(a, "mood")) continue;
            var body = new LinkedHashMap<String, Object>();
            body.put("day", day.toString());
            body.put("mood", mood);
            call(a, "PUT", "/api/spaces/" + link.getSpace() + "/mood", json.write(body));
        }
    }

    /**
     * Give a demonstration space a past.
     *
     * <p>Only the demo seeder calls this, and the app answers it only to the service key — a browser
     * cannot reach it through the portal proxy, which blocks `api/spaces` outright. The app refuses
     * to let a *person* write a day older than yesterday, deliberately, because a person must not be
     * able to claim a week they did not live; furnishing a demonstration space is not that.
     */
    public void fillDemoHistory(ClientApp link, int days) {
        var a = app(link.getAppCode()).orElse(null);
        if (a == null || !a.ready() || link.getSpace().isBlank()) return;
        call(a, "POST", "/api/spaces/" + link.getSpace() + "/demo", json.write(Map.of("days", days)));
        refresh(a, link, true);
    }

    /**
     * What the app said, as something a caller can tell apart. `status` 0 is "nothing came back".
     * A body-or-null is enough for a read that falls back to what is already known; it is not enough
     * for a decision, because "no" and "no answer" are different facts.
     */
    record Answer(int status, String body) {
        boolean ok() { return status >= 200 && status < 300; }
        boolean gone() { return status == 404 || status == 410; }
    }

    private String call(ExternalApp a, String method, String path, String body) {
        var res = ask(a, method, path, body);
        return res.ok() ? res.body() : null;
    }

    private Answer ask(ExternalApp a, String method, String path, String body) {
        try {
            var req = HttpRequest.newBuilder(URI.create(a.baseUrl().replaceAll("/+$", "") + path))
                    .timeout(Duration.ofSeconds(6))
                    .header("X-Polaris-Key", a.serviceKey())
                    .header("Content-Type", "application/json")
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                    .build();
            var res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() >= 200 && res.statusCode() < 300) return new Answer(res.statusCode(), res.body().isBlank() ? "{}" : res.body());
            log.warn("app {} answered {} on {}", a.code(), res.statusCode(), path);
            return new Answer(res.statusCode(), res.body());
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            log.warn("app {} is unreachable: {}", a.code(), e.toString());
            return new Answer(0, null);
        }
    }
}
