package app.lyra.kabinet;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Connecting a client to an external mini-app. In place of the real Polaris Atlas there is
 * a small HTTP stub that behaves like its spaces API.
 */
class ClientAppTest extends IntegrationTest {
    private static HttpServer stub;
    private static final AtomicReference<String> lastPath = new AtomicReference<>("");
    private static final AtomicReference<String> lastKey = new AtomicReference<>("");
    private static final AtomicReference<String> lastBody = new AtomicReference<>("");
    /** What the stub answers a reopen with; a test that changes it puts 200 back. */
    private static final java.util.concurrent.atomic.AtomicInteger reopenStatus = new java.util.concurrent.atomic.AtomicInteger(200);
    private static final java.util.concurrent.atomic.AtomicInteger revokeStatus = new java.util.concurrent.atomic.AtomicInteger(200);

    @DynamicPropertySource
    static void app(DynamicPropertyRegistry registry) throws IOException {
        stub = HttpServer.create(new InetSocketAddress(0), 0);
        stub.createContext("/api/spaces", exchange -> {
            lastPath.set(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            lastKey.set(String.valueOf(exchange.getRequestHeaders().getFirst("X-Polaris-Key")));
            String path = exchange.getRequestURI().getPath();
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String body;
            if (path.endsWith("/restore")) body = "{\"space\":\"sp1\",\"status\":\"active\",\"open\":true,\"capabilities\":{\"goals\":true},\"fresh_from\":{}}";
            else if (path.endsWith("/capabilities")) body = "{\"space\":\"sp1\",\"status\":\"active\",\"open\":true,\"capabilities\":{\"programs\":true,\"journal\":false},\"fresh_from\":{\"goals\":\"2026-09-19\"}}";
            else if (path.endsWith("/revoke")) body = "{\"space\":\"sp1\",\"status\":\"grace\",\"open\":true,\"days_left\":3}";
            else if (path.endsWith("/reopen")) body = "{\"space\":\"sp1\",\"status\":\"active\",\"open\":true,\"days_left\":null}";
            else if (path.endsWith("/demo")) body = "{\"days\":18}";
            else if (path.endsWith("/spheres")) body = "[{\"key\":\"health\",\"name\":\"Здоров'я\"},{\"key\":\"growth\",\"name\":\"Розвиток\"}]";
            else if (path.endsWith("/goals")) body = "{\"id\":7,\"title\":\"Лягати до 23:30\",\"sphere\":\"health\",\"set_by\":\"therapist\"}";
            else if (path.endsWith("/progress")) body = "{\"space\":\"sp1\",\"status\":\"active\",\"open\":true,\"days_left\":null,\"program\":{\"name\":\"Кайдзен\",\"day\":8,\"length\":21,\"adherence\":86},\"goals\":{\"active\":2,\"achieved\":1},\"days_logged\":12,\"metrics_logged\":5}";
            else body = "{\"space\":\"sp1\",\"token\":\"tok\",\"url\":\"http://localhost:8801/s/tok\"}";
            byte[] out = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(path.endsWith("/reopen") ? reopenStatus.get() : path.endsWith("/revoke") ? revokeStatus.get() : 200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        // what the app says about itself: LYRA draws its dialogs from this, not from what it knows of Atlas
        stub.createContext("/api/manifest", exchange -> {
            byte[] out = ("{\"version\":1,\"id\":\"polaris_atlas\",\"accepts\":[\"mood\"],\"keep\":\"api/space/claim\","
                    + "\"capabilities\":[{\"key\":\"goals\",\"default\":true,\"label\":{\"uk\":\"Цілі\",\"en\":\"Goals\"}}],"
                    + "\"setup\":[{\"key\":\"length_days\",\"type\":\"number\",\"min\":7,\"max\":90,\"default\":21,\"label\":{\"uk\":\"Днів\",\"en\":\"Days\"}}]}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        // the app's own page, which the portal frames through the proxy
        stub.createContext("/", exchange -> {
            byte[] out = "<html>atlas</html>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        stub.start();
        registry.add("app.apps[0].code", () -> "polaris_atlas");
        registry.add("app.apps[0].name", () -> "Polaris Atlas");
        registry.add("app.apps[0].summary", () -> "Звички і марафон");
        registry.add("app.apps[0].base-url", () -> "http://localhost:" + stub.getAddress().getPort());
        registry.add("app.apps[0].service-key", () -> "secret");
        // A second app, so the contract is exercised by more than the one product it was written for.
        // Everything here has been "the marketplace" while having exactly one thing in it; the cheap
        // way to find out whether the second one costs a rewrite is to put a second one in, now,
        // before there is a real one to be disappointed by.
        registry.add("app.apps[1].code", () -> "second_app");
        registry.add("app.apps[1].name", () -> "Друга апка");
        registry.add("app.apps[1].tab", () -> "Друга");
        registry.add("app.apps[1].summary", () -> "Щоб контракт мав більше одного клієнта");
        registry.add("app.apps[1].base-url", () -> "http://localhost:" + stub.getAddress().getPort());
        registry.add("app.apps[1].service-key", () -> "secret");
    }

    @org.springframework.beans.factory.annotation.Autowired
    private app.lyra.kabinet.method.MethodRepository catalogue;
    @org.springframework.beans.factory.annotation.Autowired
    private app.lyra.kabinet.method.MethodLicenseRepository licences;
    @org.springframework.beans.factory.annotation.Autowired
    private app.lyra.kabinet.therapist.TherapistRepository therapists;
    @org.springframework.beans.factory.annotation.Autowired
    private app.lyra.kabinet.app.ClientAppRepository links;

    /**
     * The licence that opens the app.
     *
     * «Кайдзен-марафон» is priced in the catalogue and marked as delivered by this app, so connecting
     * it is what that price buys — there is no other thing to sell, because LYRA refuses to run an
     * app-delivered method. Without this every test here would be testing the paywall.
     */
    private void licensed() {
        long me = therapists.findByEmailIgnoreCase(email).orElseThrow().getId();
        for (var m : catalogue.findAllByAppCodeAndTherapistIdIsNull("polaris_atlas")) {
            if (m.getPriceCents() == 0) continue;
            var l = licences.findByTherapistIdAndMethodId(me, m.getId())
                    .orElseGet(() -> { var x = new app.lyra.kabinet.method.MethodLicense();
                        x.setTherapistId(me); x.setMethodId(m.getId()); return x; });
            l.setStatus("granted");
            licences.save(l);
        }
    }

    /** The stub is a real socket; leaving it open leaks a port for the rest of the JVM's life. */
    @AfterAll
    static void stopStub() {
        if (stub != null) stub.stop(0);
    }

    @Test
    void therapist_connects_a_client_to_an_app_sees_progress_and_can_revoke() throws Exception {
        licensed();
        long c = client("Ніна");
        var before = get("/api/clients/" + c + "/apps");
        assertThat(before.status()).as(before.text()).isEqualTo(200);
        assertThat(before.body().get(0).get("code").asText()).isEqualTo("polaris_atlas");
        assertThat(before.body().get(0).get("connected").asBoolean()).isFalse();
        assertThat(before.body().get(0).get("ready").asBoolean()).isTrue();

        Res made = post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        assertThat(made.status()).as(made.text()).isEqualTo(201);
        assertThat(made.body().get(0).get("connected").asBoolean()).isTrue();
        // never the space's own address: `{app}/s/{token}` is the client's one-time key to their own
        // space, and this screen used to render it as an href — the token in the therapist's DOM, in
        // their history and in every screenshot, and a year-long cookie making them a signed-in user
        // of their client's private space. The test asked for the leak by name.
        assertThat(made.body().get(0).get("url").asText()).isEmpty();
        assertThat(lastKey.get()).isEqualTo("secret");

        // progress is pulled from the app and shown to the therapist
        var withProgress = get("/api/clients/" + c + "/apps").body().get(0);
        assertThat(withProgress.at("/progress/program/day").asInt()).isEqualTo(8);
        assertThat(withProgress.at("/progress/status").asString()).isEqualTo("active");
        assertThat(withProgress.at("/progress/program/adherence").asInt()).isEqualTo(86);

        // the client sees the app in the portal
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String tok = url.substring(url.lastIndexOf("/c/") + 3);
        var portal = call(HttpMethod.GET, "/api/portal/" + tok, null, null);
        assertThat(portal.at("apps")).hasSize(1);
        // the space token never reaches the browser: the portal opens the app through our own proxy,
        // and an address in an href is an address in the DOM, in history and in every screenshot
        assertThat(portal.body().at("/apps/0/url").asString()).isEmpty();
        assertThat(portal.text()).doesNotContain("/s/tok");

        // connecting again does not spawn extra spaces
        long linkId = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        assertThat(get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong()).isEqualTo(linkId);

        // revocation: the app has been notified, and the therapist sees the connection as closed
        assertThat(delete("/api/client-apps/" + linkId).status()).isEqualTo(204);
        assertThat(lastPath.get()).endsWith("/revoke");
        assertThat(get("/api/clients/" + c + "/apps").body().get(0).get("connected").asBoolean()).isFalse();

        // the client, though, keeps seeing it for the grace days — with the countdown
        var after = call(HttpMethod.GET, "/api/portal/" + tok, null, null);
        assertThat(after.at("apps")).hasSize(1);
        assertThat(after.body().at("/apps/0/status").asString()).isEqualTo("grace");
        assertThat(after.body().at("/apps/0/days_left").asInt()).isEqualTo(3);
        // and which day of the programme they are on: revoking must not wipe what was known
        assertThat(after.body().at("/apps/0/program/day").asInt()).isEqualTo(8);
    }

    /**
     * Two apps, and nothing in LYRA had to change for the second one.
     *
     * This is the only test of the marketplace as a marketplace. Everything else here exercises the
     * contract through the single product it was written for, which proves that the contract fits
     * that product and nothing else. The second app is a line in the registry and a stub; if it ever
     * stops being that, the contract has grown a dependency on Polaris Atlas and this test is where
     * it will be noticed.
     */
    @Test
    void a_second_app_needs_no_change_in_lyra() throws Exception {
        licensed();
        long c = client("Ніна");
        assertThat(get("/api/clients/" + c + "/apps").body()).hasSize(2);

        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        // no paid method names the second one, so its own licence question does not arise
        assertThat(post("/api/clients/" + c + "/apps", Map.of("app_code", "second_app")).status()).isEqualTo(201);

        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String tok = url.substring(url.lastIndexOf("/c/") + 3);
        var portal = call(HttpMethod.GET, "/api/portal/" + tok, null, null);
        assertThat(portal.at("apps")).hasSize(2);
        // each is its own place, named by itself
        assertThat(portal.body().at("/apps/0/code").asString()).isEqualTo("polaris_atlas");
        assertThat(portal.body().at("/apps/1/tab").asString()).isEqualTo("Друга");
        // and each opens through the proxy under its own code
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok + "/app/second_app/", null, null).status()).isEqualTo(200);
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok + "/app/second_app/api/spaces", null, null).status()).isEqualTo(403);

        // revoking one leaves the other alone
        long second = get("/api/clients/" + c + "/apps").body().get(1).get("link_id").asLong();
        assertThat(delete("/api/client-apps/" + second).status()).isEqualTo(204);
        assertThat(get("/api/clients/" + c + "/apps").body().get(0).get("connected").asBoolean()).isTrue();
        assertThat(get("/api/clients/" + c + "/apps").body().get(1).get("connected").asBoolean()).isFalse();
    }

    /**
     * A therapist can look at the app before they hand it to somebody in therapy.
     *
     * They had one sentence of description and no other way to know what the first day looks like —
     * and they were prescribing a twenty-one-day behavioural intervention with it. The preview is a
     * real space with a lived-in past in it, served through our own origin exactly as the client's
     * will be, and read-only: a therapist's signed-in session is a thing worth forging against, so
     * this door is not exempt from CSRF the way the portal's is, and no verb but GET goes through it.
     */
    @Test
    void a_therapist_can_look_at_the_app_before_giving_it_to_anyone() throws Exception {
        assertThat(post("/api/apps/polaris_atlas/preview", Map.of()).status()).isEqualTo(200);
        // the space it made is a demonstration, not a person's: it carries a past
        assertThat(lastPath.get()).endsWith("/demo");

        var page = get("/api/apps/polaris_atlas/preview/view/");
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.text()).contains("atlas");

        // look, don't press — and never the service API, whichever door you came through
        assertThat(post("/api/apps/polaris_atlas/preview/view/api/days/2026-09-20/mood", Map.of("mood", 1)).status())
                .isEqualTo(405);
        var blocked = get("/api/apps/polaris_atlas/preview/view/api/spaces");
        assertThat(blocked.status()).as(blocked.text()).isEqualTo(403);
        // 400 counts: Spring's own firewall refuses the escaped spelling before we see it
        assertThat(get("/api/apps/polaris_atlas/preview/view/%61pi/spaces").status()).isIn(400, 403);

        // closing it closes the space
        assertThat(delete("/api/apps/polaris_atlas/preview").status()).isEqualTo(204);
        assertThat(lastPath.get()).endsWith("/revoke");
        assertThat(get("/api/apps/polaris_atlas/preview/view/").status()).isEqualTo(404);
    }

    /**
     * The therapist can put something inside the app, not only start it.
     *
     * Everything they could write used to be decided once, at the moment of connecting: the
     * programme's length, its rest day, one sentence of introduction. After that a method delivered
     * by an app was a method they could start and then only watch, which makes the app a link to a
     * website rather than a place the work happens.
     */
    @Test
    void the_therapist_sets_a_goal_inside_the_clients_app() throws Exception {
        licensed();
        long c = client("Ніна");
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        long linkId = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();

        // the areas come from the app, in the app's own words
        var areas = get("/api/client-apps/" + linkId + "/areas");
        assertThat(areas.status()).isEqualTo(200);
        assertThat(areas.text()).contains("Здоров'я");

        var made = post("/api/client-apps/" + linkId + "/goals",
                Map.of("title", "Лягати до 23:30", "area", "health", "priority", 3));
        assertThat(made.status()).as(made.text()).isEqualTo(201);
        assertThat(lastPath.get()).isEqualTo("POST /api/spaces/sp1/goals");
        assertThat(lastBody.get()).contains("Лягати до 23:30").contains("health");

        // another therapist's connection is not theirs to write into
        var other = register(uniqueEmail(), PASSWORD, "Інша");
        assertThat(call(HttpMethod.POST, "/api/client-apps/" + linkId + "/goals",
                Map.of("title", "Чуже"), other).status()).isEqualTo(404);
    }

    /**
     * The address the app hands back is never kept anywhere.
     *
     * `{app}/s/{token}` is the client's one-time key to their own space. It was taken out of the
     * payload and out of the portal's, and left sitting in the column it had always been written to —
     * read by nothing, for ever. A leak closed at the surface and left at rest is the half nobody
     * looks at again.
     */
    @Test
    void the_space_token_is_not_kept_anywhere() throws Exception {
        licensed();
        long c = client("Ніна");
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        long linkId = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();
        assertThat(links.findById(linkId).orElseThrow().getUrl()).isEmpty();
        assertThat(links.findById(linkId).orElseThrow().getSpace()).isEqualTo("sp1");
    }

    /**
     * The price on a method an app delivers is the price of the app.
     *
     * «Кайдзен-марафон» costs 490 грн as a licence for the *method*, and that method is marked as
     * delivered by an app — which LYRA therefore refuses to run, and whose content it no longer even
     * stores. So the therapist was buying a licence for something this product will not deliver,
     * while the app that does deliver it could be connected for nothing. One of the two had to mean
     * something.
     */
    @Test
    void the_app_that_delivers_a_paid_method_needs_that_method_s_licence() throws Exception {
        long c = client("Ніна");
        var refused = post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        assertThat(refused.status()).as(refused.text()).isEqualTo(402);
        assertThat(get("/api/clients/" + c + "/apps").body().get(0).get("connected").asBoolean()).isFalse();

        licensed();
        assertThat(post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas")).status()).isEqualTo(201);
    }

    /**
     * The mood of a day is the portal's fact, and it travels into the app that needs it.
     *
     * Both products asked the same 1–5 question and only the portal listened: below the bottom of that
     * scale it opens «Якщо важко», and the app's own day rating had no such path anywhere. So the app
     * stopped asking, and the one number it needs for its projection arrives from here instead.
     */
    @Test
    void a_check_in_sends_the_day_s_mood_to_the_connected_app() throws Exception {
        licensed();
        long c = client("Ніна");
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String tok = url.substring(url.lastIndexOf("/c/") + 3);

        lastPath.set("");
        assertThat(call(HttpMethod.POST, "/api/portal/" + tok + "/checkins",
                Map.of("mood", 2, "note", "важкий день"), null).status()).isEqualTo(201);

        // delivered off the request thread, after the row exists — so the assertion waits for it
        String path = "";
        for (int i = 0; i < 60 && !path.endsWith("/mood"); i++) {
            Thread.sleep(50);
            path = lastPath.get();
        }
        assertThat(path).isEqualTo("PUT /api/spaces/sp1/mood");
        assertThat(lastBody.get()).contains("\"mood\":2");
        // the note the person wrote stays here: only the number was ever the app's business
        assertThat(lastBody.get()).doesNotContain("важкий день");

        // and taking it back travels too: «Повернути» that works on one of two screens is not a way back
        long id = call(HttpMethod.GET, "/api/portal/" + tok, null, null).body()
                .at("/checkins/0/id").asLong();
        lastBody.set("");
        assertThat(call(HttpMethod.DELETE, "/api/portal/" + tok + "/checkins/" + id, null, null).status())
                .isEqualTo(204);
        String body = "";
        for (int i = 0; i < 60 && !body.contains("mood"); i++) {
            Thread.sleep(50);
            body = lastBody.get();
        }
        assertThat(body).contains("\"mood\":null");
    }

    /**
     * The portal keeps the app's tab for the grace days and tells the client the space is theirs for
     * three more. The proxy behind that tab looked only for a connection that had not been revoked, so
     * at exactly the moment therapy ended the person was promised their programme and shown a frame
     * that answered 404 — and then the "the app is not answering" banner.
     */
    @Test
    void the_app_still_opens_through_the_proxy_during_the_grace_days() throws Exception {
        licensed();
        long c = client("Ніна");
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String tok = url.substring(url.lastIndexOf("/c/") + 3);
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        long linkId = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok + "/app/polaris_atlas/", null, null).status()).isEqualTo(200);

        assertThat(delete("/api/client-apps/" + linkId).status()).isEqualTo(204);
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok + "/app/polaris_atlas/", null, null).status()).isEqualTo(200);
    }

    /**
     * Everybody reaches an app through LYRA, with a therapist behind them or without one. A client who
     * kept their space during the grace days used to lose the tab the day those ran out — LYRA had never
     * been told, and went on counting down.
     */
    @Test
    void a_space_the_client_kept_stays_open_through_lyra_after_the_grace_days() throws Exception {
        licensed();
        long c = client("Ніна");
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String tok = url.substring(url.lastIndexOf("/c/") + 3);
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        long linkId = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();

        // While the work is going on there is nothing to keep — whatever the app answers. «Keep» on a live
        // space was a way out of the therapist's limits, and LYRA wrote it down as if it had happened.
        call(HttpMethod.POST, "/api/portal/" + tok + "/app/polaris_atlas/api/space/claim", Map.of(), null);
        assertThat(links.findById(linkId).orElseThrow().getKeptAt()).isNull();

        delete("/api/client-apps/" + linkId);

        // the app's own «keep» call, seen going through the proxy
        assertThat(call(HttpMethod.POST, "/api/portal/" + tok + "/app/polaris_atlas/api/space/claim", Map.of(), null).status()).isEqualTo(200);
        assertThat(links.findById(linkId).orElseThrow().getKeptAt()).isNotNull();

        // the grace days are long gone
        var link = links.findById(linkId).orElseThrow();
        link.setRevokedAt(java.time.Instant.now().minus(java.time.Duration.ofDays(40)));
        links.save(link);
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok + "/app/polaris_atlas/", null, null).status()).isEqualTo(200);
        var row = call(HttpMethod.GET, "/api/portal/" + tok, null, null).body().at("/apps/0");
        assertThat(row.get("status").asString()).isEqualTo("personal");
        assertThat(row.get("days_left").isNull()).isTrue();

        // It is theirs, so it cannot be taken back under a therapist: the cabinet does not offer to, says
        // whose it is, and giving the app again makes a new space rather than reopening the kept one.
        var mine = get("/api/clients/" + c + "/apps").body().get(0);
        assertThat(mine.get("reopenable").asBoolean()).isFalse();
        assertThat(mine.at("/progress/status").asString()).isEqualTo("personal");
        assertThat(post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas")).status()).isEqualTo(201);
        assertThat(lastPath.get()).isEqualTo("POST /api/spaces");
        assertThat(links.findById(linkId).orElseThrow().getRevokedAt()).as("the kept one is untouched").isNotNull();
        // one tab in the portal, not two with one name
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok, null, null).body().get("apps")).hasSize(1);
        // When that new work ends too, its days are what the portal shows — it can only be kept while it
        // can be reached, and the space kept earlier must not stand in front of it until it locks.
        long second = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();
        delete("/api/client-apps/" + second);
        var now = call(HttpMethod.GET, "/api/portal/" + tok, null, null).body().get("apps");
        assertThat(now).hasSize(1);
        assertThat(now.get(0).get("status").asString()).isEqualTo("grace");
        call(HttpMethod.POST, "/api/portal/" + tok + "/app/polaris_atlas/api/space/claim", Map.of(), null);
        assertThat(links.findById(second).orElseThrow().getKeptAt()).as("the keep landed on the space in grace").isNotNull();

        // and somebody who did not keep theirs is, as before, let go of
        long d = client("Андрій");
        String url2 = post("/api/clients/" + d + "/access", Map.of()).str("url");
        String tok2 = url2.substring(url2.lastIndexOf("/c/") + 3);
        post("/api/clients/" + d + "/apps", Map.of("app_code", "polaris_atlas"));
        long link2 = get("/api/clients/" + d + "/apps").body().get(0).get("link_id").asLong();
        delete("/api/client-apps/" + link2);
        var gone = links.findById(link2).orElseThrow();
        gone.setRevokedAt(java.time.Instant.now().minus(java.time.Duration.ofDays(40)));
        links.save(gone);
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok2 + "/app/polaris_atlas/", null, null).status()).isEqualTo(404);
    }

    /**
     * The proxy is the widest path a magic link can reach: any verb, any body, forwarded under a claim
     * that speaks for the client's whole space. It had no ceiling and no test — the sweep that bounded the
     * conversation looked for `resolve(token, kind)`, and this file resolves the token itself.
     */
    @Test
    void the_app_proxy_refuses_the_service_api_however_it_is_spelled_and_has_a_ceiling() throws Exception {
        licensed();
        long c = client("Ніна");
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String tok = url.substring(url.lastIndexOf("/c/") + 3);
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        String base = "/api/portal/" + tok + "/app/polaris_atlas/";

        // the app's own service API is not the client's to reach, in any spelling
        assertThat(call(HttpMethod.GET, base + "api/spaces", null, null).status()).isEqualTo(403);
        // the same, percent-escaped. Either layer may refuse it and both are correct: the servlet stack
        // rejects the spelling outright (400) or it reaches the block list and is forbidden (403). What
        // must never happen is a 200 — that is the bypass, and it is the reason both spellings are checked.
        assertThat(call(HttpMethod.GET, base + "%61pi/spaces", null, null).status()).isIn(400, 403);
        assertThat(call(HttpMethod.GET, base + "s/token", null, null).status()).isEqualTo(403);
        // and its own pages are
        assertThat(call(HttpMethod.GET, base, null, null).status()).isEqualTo(200);

        // a write through the proxy is counted, and runs out
        int last = 200;
        for (int i = 0; i < 320 && last < 400; i++) {
            last = call(HttpMethod.POST, base + "api/habits", Map.of("n", i), null).status();
        }
        assertThat(last).isEqualTo(429);
    }

    @Test
    void access_given_again_opens_the_same_space_so_the_client_keeps_the_progress() throws Exception {
        licensed();
        long c = client("Ніна");
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        long linkId = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();
        delete("/api/client-apps/" + linkId);

        // a revoked connection is shown as something that can be opened again
        var closed = get("/api/clients/" + c + "/apps").body().get(0);
        assertThat(closed.get("connected").asBoolean()).isFalse();
        assertThat(closed.get("reopenable").asBoolean()).isTrue();
        assertThat(closed.get("revoked_at").isNull()).isFalse();

        Res again = post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        assertThat(again.status()).isEqualTo(201);
        assertThat(lastPath.get()).endsWith("/reopen");
        // the same space, the same row — the client's progress is still there
        assertThat(get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong()).isEqualTo(linkId);
        assertThat(get("/api/clients/" + c + "/apps").body().get(0).get("connected").asBoolean()).isTrue();
    }

    /**
     * A revocation the app never heard has not started anybody's days. LYRA used to record it anyway: the
     * portal counted down, the app offered no way to keep a space it still thought active, and then the
     * tab was gone.
     */
    @Test
    void access_is_not_closed_in_lyra_until_the_app_has_heard_it() throws Exception {
        licensed();
        long c = client("Ніна");
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        long linkId = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();
        try {
            revokeStatus.set(503);
            assertThat(delete("/api/client-apps/" + linkId).status()).isEqualTo(502);
            assertThat(get("/api/clients/" + c + "/apps").body().get(0).get("connected").asBoolean()).isTrue();
        } finally {
            revokeStatus.set(200);
        }
        assertThat(delete("/api/client-apps/" + linkId).status()).isEqualTo(204);
        assertThat(get("/api/clients/" + c + "/apps").body().get(0).get("connected").asBoolean()).isFalse();
    }

    /** The therapist who licensed the app gets a space of their own in it: made once, the same link after. */
    @Test
    void the_therapist_gets_their_own_door_into_the_app_once_it_is_licensed() throws Exception {
        assertThat(get("/api/apps/polaris_atlas/mine").body().get("allowed").asBoolean()).isFalse();
        assertThat(post("/api/apps/polaris_atlas/mine", Map.of()).status()).isEqualTo(402);
        licensed();
        Res first = post("/api/apps/polaris_atlas/mine", Map.of());
        assertThat(first.status()).isEqualTo(200);
        assertThat(lastBody.get()).contains("\"kind\":\"own\"");
        String url = first.str("url");
        assertThat(url).startsWith("http://localhost:8801/s/");
        assertThat(post("/api/apps/polaris_atlas/mine", Map.of()).str("url")).isEqualTo(url);
        assertThat(get("/api/apps/polaris_atlas/mine").str("url")).isEqualTo(url);
    }

    /** The rights and the setup form come from the app. LYRA has no list of its own to fall out of date. */
    @Test
    void the_app_describes_itself_and_the_cabinet_is_told() throws Exception {
        licensed();
        long c = client("Ніна");
        var app = get("/api/clients/" + c + "/apps").body().get(0);
        assertThat(app.at("/manifest/capabilities/0/key").asString()).isEqualTo("goals");
        assertThat(app.at("/manifest/capabilities/0/label/uk").asString()).isEqualTo("Цілі");
        assertThat(app.at("/manifest/setup/0/max").asInt()).isEqualTo(90);
    }

    /**
     * An app that is down is not an app that has forgotten somebody. A failed reopen used to fall through
     * to "create a new space": the client came back to a blank programme and the old one was orphaned.
     */
    @Test
    void an_app_that_does_not_answer_a_reopen_never_costs_the_client_their_space() throws Exception {
        licensed();
        long c = client("Ніна");
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        long linkId = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();
        delete("/api/client-apps/" + linkId);
        try {
            reopenStatus.set(503);
            Res down = post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
            assertThat(down.status()).isEqualTo(502);
            assertThat(lastPath.get()).as("no new space was asked for").endsWith("/reopen");
            var still = get("/api/clients/" + c + "/apps").body().get(0);
            assertThat(still.get("connected").asBoolean()).isFalse();
            assertThat(still.get("reopenable").asBoolean()).as("and the old one can still be opened").isTrue();

            // the app really has deleted it: only then is a fresh space the right answer
            reopenStatus.set(404);
            Res fresh = post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
            assertThat(fresh.status()).isEqualTo(201);
            assertThat(lastPath.get()).isEqualTo("POST /api/spaces");
        } finally {
            reopenStatus.set(200);
        }
    }

    /** The therapist sets the app up for the client: which screens they get and what starts right away. */
    @Test
    void the_therapist_decides_what_the_client_may_do_and_what_starts_at_once() throws Exception {
        licensed();
        long c = client("Ніна");
        Res made = post("/api/clients/" + c + "/apps", Map.of(
                "app_code", "polaris_atlas",
                "capabilities", Map.of("programs", false, "journal", true),
                "setup", Map.of("start_program", true, "days", 21, "rest_day", 0)));
        assertThat(made.status()).as(made.text()).isEqualTo(201);

        // LYRA does not interpret either of them — it passes the app its own vocabulary
        assertThat(lastPath.get()).isEqualTo("POST /api/spaces");
        var sent = json.readTree(lastBody.get());
        assertThat(sent.at("/label").asString()).isEqualTo("Ніна");
        assertThat(sent.at("/capabilities/programs").asBoolean()).isFalse();
        assertThat(sent.at("/capabilities/journal").asBoolean()).isTrue();
        assertThat(sent.at("/setup/start_program").asBoolean()).isTrue();
        assertThat(sent.at("/setup/days").asInt()).isEqualTo(21);
    }

    @Test
    void rights_can_be_changed_after_the_app_is_connected() throws Exception {
        licensed();
        long c = client("Ніна");
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        long linkId = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();

        Res patched = patch("/api/client-apps/" + linkId + "/capabilities", Map.of("programs", true, "journal", false));
        assertThat(patched.status()).as(patched.text()).isEqualTo(200);
        assertThat(lastPath.get()).isEqualTo("PATCH /api/spaces/sp1/capabilities");
        assertThat(json.readTree(lastBody.get()).at("/programs").asBoolean()).isTrue();

        // what the app answered is what the therapist sees on the card
        var shown = get("/api/clients/" + c + "/apps").body().get(0);
        assertThat(shown.at("/progress/capabilities/programs").asBoolean()).isTrue();
        assertThat(shown.at("/progress/capabilities/journal").asBoolean()).isFalse();

        var other = register(uniqueEmail(), PASSWORD, "Інший");
        assertThat(call(HttpMethod.PATCH, "/api/client-apps/" + linkId + "/capabilities", Map.of("programs", true), other).status()).isEqualTo(404);
    }

    /** A switch flicked off and on starts the client clean; a slip of that switch must be undoable. */
    @Test
    void the_therapist_can_bring_back_what_the_client_had_before_a_clean_slate() throws Exception {
        licensed();
        long c = client("Ніна");
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        long linkId = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();

        patch("/api/client-apps/" + linkId + "/capabilities", Map.of("goals", true));
        assertThat(get("/api/clients/" + c + "/apps").body().at("/0/progress/fresh_from/goals").asString()).isEqualTo("2026-09-19");

        Res back = post("/api/client-apps/" + linkId + "/capabilities/goals/restore", Map.of());
        assertThat(back.status()).as(back.text()).isEqualTo(200);
        assertThat(lastPath.get()).isEqualTo("POST /api/spaces/sp1/capabilities/goals/restore");
        assertThat(get("/api/clients/" + c + "/apps").body().at("/0/progress/fresh_from").isEmpty()).isTrue();

        var other = register(uniqueEmail(), PASSWORD, "Інший");
        assertThat(call(HttpMethod.POST, "/api/client-apps/" + linkId + "/capabilities/goals/restore", Map.of(), other).status()).isEqualTo(404);
    }

    @Test
    void an_app_of_another_therapist_is_not_found() throws Exception {
        licensed();
        long c = client("Ніна");
        post("/api/clients/" + c + "/apps", Map.of("app_code", "polaris_atlas"));
        long linkId = get("/api/clients/" + c + "/apps").body().get(0).get("link_id").asLong();
        var other = register(uniqueEmail(), PASSWORD, "Інший");
        assertThat(call(HttpMethod.GET, "/api/clients/" + c + "/apps", null, other).status()).isEqualTo(404);
        assertThat(call(HttpMethod.DELETE, "/api/client-apps/" + linkId, null, other).status()).isEqualTo(404);
    }
}
