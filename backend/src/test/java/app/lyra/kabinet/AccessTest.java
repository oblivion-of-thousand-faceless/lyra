package app.lyra.kabinet;

import app.lyra.kabinet.access.AccessService;
import app.lyra.kabinet.access.ClientAccessRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Magic links: no password, the token stored as a hash, an expiry, revocation; the client sees nothing but their tasks. */
class AccessTest extends IntegrationTest {
    @Autowired ClientAccessRepository repo;

    private record Link(long accessId, String token, String url) {}

    private Link link(long clientId, Map<String, Object> body) throws Exception {
        Res r = post("/api/clients/" + clientId + "/access", body == null ? Map.of() : body);
        assertThat(r.status()).as(r.text()).isEqualTo(201);
        String url = r.str("url");
        return new Link(r.at("access").get("id").asLong(), url.substring(url.lastIndexOf("/c/") + 3), url);
    }

    private Res portal(String token) throws Exception {
        return call(HttpMethod.GET, "/api/portal/" + token, null, null);
    }

    @Test
    void link_is_long_and_only_hash_is_stored() throws Exception {
        long c = client("Оксана");
        Link l = link(c, null);
        assertThat(l.token().length()).isGreaterThanOrEqualTo(40);
        assertThat(l.url()).contains("/c/");
        var row = repo.findById(l.accessId()).orElseThrow();
        assertThat(row.getTokenHash()).isEqualTo(AccessService.hash(l.token()));
        assertThat(row.getTokenHash()).doesNotContain(l.token());
    }

    @Test
    void therapist_list_never_exposes_token() throws Exception {
        long c = client("A");
        Link l = link(c, null);
        Res rows = get("/api/clients/" + c + "/access");
        assertThat(rows.body()).hasSize(1);
        assertThat(rows.body().get(0).propertyNames()).containsExactlyInAnyOrder(
                "id", "client_id", "expires_at", "revoked_at", "last_used_at", "created_at");
        assertThat(rows.text()).doesNotContain(l.token());
    }

    @Test
    void portal_shows_only_homework() throws Exception {
        long c = client("Оксана");
        created("/api/notes", Map.of("text", "СЕКРЕТНА НОТАТКА", "client_id", c));
        long s = session(c, Map.of("raw_notes", "СИРІ НОТАТКИ"));
        patch("/api/sessions/" + s, Map.of("protocol", Map.of("hypotheses", "ГІПОТЕЗА")));
        put("/api/clients/" + c + "/intake", Map.of("risks", "РИЗИК"));
        created("/api/clients/" + c + "/homework", Map.of("text", "Щоденник", "due_on", "2026-09-08"));
        Link l = link(c, null);

        Res r = portal(l.token());
        assertThat(r.status()).isEqualTo(200);
        // Pinned exactly, not sampled. A blacklist of words plus `contains(...)` lets a new key carrying
        // note text into the payload under any name nobody thought to forbid — and this is the guard on the
        // hardest rule in the product: the portal never sees notes, protocols, intake, payments or hidden
        // goals. A key added here is a decision, and this line is where it is made.
        assertThat(r.body().propertyNames()).containsExactlyInAnyOrder(
                "client_id", "client_name", "therapist_name", "reply_hours", "lang", "zone", "today",
                "homework", "pending_measures", "measures", "checkins", "journal", "appointments",
                "schedule", "documents", "habits", "methods", "apps", "safety_plan", "closed", "stats",
                "messages_unread",
                // the day's line: text from a catalogue that ships with the code, plus this client's own
                // like or dislike of it — nothing a therapist wrote can arrive under this key
                "quote");
        assertThat(r.str("client_name")).isEqualTo("Оксана");
        assertThat(r.at("homework")).hasSize(1);
        assertThat(r.at("homework").get(0).propertyNames()).containsExactlyInAnyOrder("id", "text", "due_on", "done_at", "reflection", "created_by");
        for (String secret : new String[]{"СЕКРЕТНА", "СИРІ", "ГІПОТЕЗА", "РИЗИК", "done_by", "session_id", "protocol", "raw_notes", "fee"}) {
            assertThat(r.text()).doesNotContain(secret);
        }
    }

    @Test
    void client_marks_task_done_without_csrf_and_therapist_sees_who() throws Exception {
        long c = client("A");
        long hw = created("/api/clients/" + c + "/homework", Map.of("text", "x")).id();
        Link l = link(c, null);
        // the portal has neither an HTTP session nor a CSRF token — a plain POST with no headers
        var res = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/portal/" + l.token() + "/homework/" + hw + "/toggle")).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentAsString()).contains("done_at");
        assertThat(get("/api/clients/" + c + "/homework").body().get(0).get("done_by").asString()).isEqualTo("client");
        Res back = call(HttpMethod.POST, "/api/portal/" + l.token() + "/homework/" + hw + "/toggle", null, null);
        assertThat(back.at("done_at").isNull()).isTrue();
    }

    @Test
    void portal_updates_last_used() throws Exception {
        long c = client("A");
        Link l = link(c, null);
        assertThat(get("/api/clients/" + c + "/access").body().get(0).get("last_used_at").isNull()).isTrue();
        portal(l.token());
        assertThat(get("/api/clients/" + c + "/access").body().get(0).get("last_used_at").isNull()).isFalse();
    }

    @Test
    void token_cannot_touch_other_clients_homework() throws Exception {
        long a = client("A"), b = client("B");
        long hwB = created("/api/clients/" + b + "/homework", Map.of("text", "x")).id();
        Link la = link(a, null);
        assertThat(call(HttpMethod.POST, "/api/portal/" + la.token() + "/homework/" + hwB + "/toggle", null, null).status()).isEqualTo(404);
    }

    @Test
    void wrong_expired_and_revoked_links_all_404() throws Exception {
        long c = client("A");
        assertThat(portal("definitely-not-a-token").status()).isEqualTo(404);
        assertThat(portal("x".repeat(200)).status()).isEqualTo(404);

        Link l1 = link(c, Map.of("ttl_days", 1));
        var row = repo.findById(l1.accessId()).orElseThrow();
        row.setExpiresAt(Instant.now().minusSeconds(1));
        repo.save(row);
        assertThat(portal(l1.token()).status()).isEqualTo(404);

        Link l2 = link(c, null);
        assertThat(portal(l2.token()).status()).isEqualTo(200);
        Res revoked = post("/api/access/" + l2.accessId() + "/revoke");
        assertThat(revoked.status()).isEqualTo(200);
        assertThat(revoked.str("revoked_at")).isNotNull();
        assertThat(portal(l2.token()).status()).isEqualTo(404);
        long hw = created("/api/clients/" + c + "/homework", Map.of("text", "x")).id();
        assertThat(call(HttpMethod.POST, "/api/portal/" + l2.token() + "/homework/" + hw + "/toggle", null, null).status()).isEqualTo(404);
    }

    @Test
    void ttl_bounds_and_delete_client_kills_links() throws Exception {
        long c = client("A");
        assertThat(post("/api/clients/" + c + "/access", Map.of("ttl_days", 0)).status()).isEqualTo(422);
        assertThat(post("/api/clients/" + c + "/access", Map.of("ttl_days", 400)).status()).isEqualTo(422);
        Link l = link(c, null);
        delete("/api/clients/" + c);
        assertThat(portal(l.token()).status()).isEqualTo(404);
    }

    @Test
    void portal_page_is_separate_html_without_cabinet_code() throws Exception {
        var res = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/c/whatever"))
                .andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        String html = res.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(html).contains("portal/main.tsx").doesNotContain("src/main.tsx");
        // `contains("script-src 'self'")` is also true of `script-src 'self' 'unsafe-inline'`, which is the
        // one thing the rule forbids: the look is applied by `/theme.js` from its own file precisely
        // because no inline script is allowed on this page.
        String csp = res.getHeader("Content-Security-Policy");
        String scripts = java.util.Arrays.stream(csp.split(";")).map(String::strip)
                .filter(d -> d.startsWith("script-src")).findFirst().orElse("");
        assertThat(scripts).isEqualTo("script-src 'self'");   // no 'unsafe-inline', which is the whole point
    }

    /** A client keeps a list of their own on the same calendar as the therapist's tasks — and only their own is theirs to change. */
    @Test
    void a_client_plans_their_own_days() throws Exception {
        long c = client("Ніна");
        created("/api/clients/" + c + "/homework", Map.of("text", "Від терапевта", "due_on", "2026-09-25"));
        Link l = link(c, null);
        var mine = call(HttpMethod.POST, "/api/portal/" + l.token() + "/homework", Map.of("text", "Подзвонити сестрі", "due_on", "2026-09-26"), null);
        assertThat(mine.status()).isEqualTo(200);
        assertThat(mine.body().get("created_by").asString()).isEqualTo("client");
        long id = mine.body().get("id").asLong();
        var all = portal(l.token()).body().at("/homework");
        assertThat(all).hasSize(2);
        // the therapist's task cannot be rewritten or removed by the client
        long theirs = all.get(0).get("created_by").asString().equals("therapist") ? all.get(0).get("id").asLong() : all.get(1).get("id").asLong();
        assertThat(call(HttpMethod.PATCH, "/api/portal/" + l.token() + "/homework/" + theirs, Map.of("text", "x"), null).status()).isEqualTo(404);
        assertThat(call(HttpMethod.DELETE, "/api/portal/" + l.token() + "/homework/" + theirs, null, null).status()).isEqualTo(404);
        // their own can
        assertThat(call(HttpMethod.PATCH, "/api/portal/" + l.token() + "/homework/" + id, Map.of("text", "Подзвонити мамі", "due_on", "2026-09-27"), null).body().get("text").asString()).isEqualTo("Подзвонити мамі");
        assertThat(call(HttpMethod.POST, "/api/portal/" + l.token() + "/homework", Map.of("text", ""), null).status()).isEqualTo(422);
        assertThat(call(HttpMethod.DELETE, "/api/portal/" + l.token() + "/homework/" + id, null, null).status()).isEqualTo(204);
        assertThat(portal(l.token()).body().at("/homework")).hasSize(1);
        // and the therapist sees whose word a task is
        assertThat(get("/api/clients/" + c + "/homework").body().get(0).get("created_by").asString()).isEqualTo("therapist");
    }
}
