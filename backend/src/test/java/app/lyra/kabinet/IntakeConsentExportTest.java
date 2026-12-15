package app.lyra.kabinet;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class IntakeConsentExportTest extends IntegrationTest {
    @org.springframework.beans.factory.annotation.Autowired javax.sql.DataSource dataSource;


    @Test
    void intake_is_empty_by_default_and_put_replaces_whole() throws Exception {
        long c = client("Оксана");
        Res r = get("/api/clients/" + c + "/intake");
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.str("request")).isEqualTo("");
        assertThat(r.at("updated_at").isNull()).isTrue();

        Res saved = put("/api/clients/" + c + "/intake", Map.of("request", "  панічні атаки ", "risks", "немає"));
        assertThat(saved.str("request")).isEqualTo("панічні атаки");
        assertThat(saved.str("expectations")).isEqualTo("");
        put("/api/clients/" + c + "/intake", Map.of("request", "оновлено"));
        Res again = get("/api/clients/" + c + "/intake");
        assertThat(again.str("request")).isEqualTo("оновлено");
        assertThat(again.str("risks")).isEqualTo("");
        assertThat(get("/api/clients/999999/intake").status()).isEqualTo(404);
    }

    @Test
    void consent_grant_revoke_keeps_history_and_unknown_kind_rejected() throws Exception {
        long c = client("A");
        Res first = created("/api/clients/" + c + "/consents", Map.of("kind", "notes", "note", "усно, 2026-09-01"));
        assertThat(first.at("revoked_at").isNull()).isTrue();
        assertThat(post("/api/consents/" + first.id() + "/revoke").str("revoked_at")).isNotNull();
        Res second = created("/api/clients/" + c + "/consents", Map.of("kind", "notes"));
        var ids = get("/api/clients/" + c + "/consents").body().valueStream().map(n -> n.get("id").asLong()).toList();
        assertThat(ids).containsExactly(second.id(), first.id());
        assertThat(post("/api/clients/" + c + "/consents", Map.of("kind", "biometrics")).status()).isEqualTo(422);
    }

    @Test
    void everything_works_without_any_consent() throws Exception {
        // GDPR 7(4): the absence of consent breaks nothing
        long c = client("A");
        assertThat(get("/api/clients/" + c + "/consents").body()).isEmpty();
        assertThat(post("/api/notes", Map.of("text", "x", "client_id", c)).status()).isEqualTo(201);
        long s = session(c, Map.of("raw_notes", "Гіпотеза: x"));
        assertThat(post("/api/sessions/" + s + "/protocol/generate").status()).isEqualTo(200);
        assertThat(post("/api/clients/" + c + "/homework", Map.of("text", "x")).status()).isEqualTo(201);
        assertThat(post("/api/clients/" + c + "/access", Map.of()).status()).isEqualTo(201);
        assertThat(put("/api/clients/" + c + "/intake", Map.of("request", "x")).status()).isEqualTo(200);
    }

    @Test
    void export_contains_everything_about_client_and_nothing_foreign() throws Exception {
        long c = client("Оксана");
        put("/api/clients/" + c + "/intake", Map.of("request", "запит"));
        long s = session(c, Map.of("raw_notes", "сире"));
        created("/api/notes", Map.of("text", "нотатка", "client_id", c));
        created("/api/clients/" + c + "/homework", Map.of("text", "дз", "session_id", s));
        created("/api/clients/" + c + "/consents", Map.of("kind", "notes"));
        long other = client("Інший");
        created("/api/notes", Map.of("text", "ЧУЖА", "client_id", other));

        Res r = get("/api/clients/" + c + "/export");
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.at("client").get("name").asString()).isEqualTo("Оксана");
        assertThat(r.at("intake").get("request").asString()).isEqualTo("запит");
        assertThat(r.at("sessions").get(0).get("raw_notes").asString()).isEqualTo("сире");
        assertThat(r.at("notes").get(0).get("text").asString()).isEqualTo("нотатка");
        assertThat(r.at("homework").get(0).get("text").asString()).isEqualTo("дз");
        assertThat(r.at("consents").get(0).get("kind").asString()).isEqualTo("notes");
        assertThat(r.text()).doesNotContain("ЧУЖА");
        assertThat(get("/api/clients/999999/export").status()).isEqualTo(404);
        // "nothing foreign" is about another *therapist*, not another client of this one: the rule the
        // contract repeats most is that touching someone else's object is a 404, never a 403
        var stranger = register(uniqueEmail(), PASSWORD, "Інший");
        assertThat(call(HttpMethod.GET, "/api/clients/" + c + "/export", null, stranger).status()).isEqualTo(404);

        // The name of this test used to be the whole of its ambition: it asserted the six keys the
        // export happened to carry, so a person's copy could lose a seventh domain and stay green.
        // Every domain the practice stores about a person is named here on purpose — adding one to
        // the product means adding it here, which is the only way "everything" stays true.
        var keys = new java.util.ArrayList<String>();
        r.body().propertyNames().forEach(keys::add);
        assertThat(keys).contains("client", "intake", "sessions", "notes", "homework", "consents",
                "measures", "checkins", "journal", "goals", "habits", "safety_plan", "documents",
                "payments", "packages", "appointments", "messages", "method_runs", "apps", "access_log");
    }

    /** What is in those domains, not only that the keys exist. */
    @Test
    void export_carries_the_questionnaires_the_mood_the_journal_and_the_conversation() throws Exception {
        long c = client("Ніна");
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String tok = url.substring(url.lastIndexOf("/c/") + 3);
        // the mood and the journal are the client's own, so they are written from the client's side
        call(HttpMethod.POST, "/api/portal/" + tok + "/checkins", Map.of("mood", 4, "note", "спокійний вечір"), null);
        call(HttpMethod.POST, "/api/portal/" + tok + "/journal", Map.of("kind", "journal", "text", "думка на ніч"), null);
        created("/api/clients/" + c + "/goals", Map.of("title", "менше уникати"));
        created("/api/clients/" + c + "/habits", Map.of("title", "прогулянка"));
        created("/api/clients/" + c + "/measures", Map.of("instrument", "phq9"));
        post("/api/clients/" + c + "/messages", Map.of("body", "як тиждень?"));
        call(HttpMethod.POST, "/api/portal/" + tok + "/messages", Map.of("body", "нормально"), null);

        // a private entry is the one thing a person can keep from their therapist, and this file is the
        // therapist's download: completeness does not outrank it
        call(HttpMethod.POST, "/api/portal/" + tok + "/journal",
                Map.of("kind", "journal", "text", "ТІЛЬКИ ДЛЯ МЕНЕ", "private_entry", true), null);

        Res r = get("/api/clients/" + c + "/export");
        assertThat(r.text()).doesNotContain("ТІЛЬКИ ДЛЯ МЕНЕ");
        // the therapist's own address is not part of the client's data either
        assertThat(r.text()).doesNotContain("\"ip\"");
        // and the client's own copy does carry their private words, in full, with no ninety-day window
        Res mine = call(HttpMethod.GET, "/api/portal/" + tok + "/export", null, null);
        assertThat(mine.text()).contains("ТІЛЬКИ ДЛЯ МЕНЕ");

        assertThat(r.at("checkins").get(0).get("note").asString()).isEqualTo("спокійний вечір");
        assertThat(r.at("journal").get(0).get("text").asString()).isEqualTo("думка на ніч");
        assertThat(r.at("goals").get(0).get("title").asString()).isEqualTo("менше уникати");
        assertThat(r.at("habits").get(0).get("title").asString()).isEqualTo("прогулянка");
        assertThat(r.at("measures").get(0).get("instrument").asString()).isEqualTo("phq9");
        assertThat(r.at("messages")).hasSize(2);
        assertThat(r.at("messages").get(1).get("body").asString()).isEqualTo("нормально");
    }

    /**
     * The other direction of "everything": nothing about a person exists that the export forgets.
     *
     * The list in the test above says which keys must be there, which catches a domain being dropped. It
     * cannot catch a domain being *added* — and three already had been: the client's own reschedule asks,
     * the feedback they wrote, and the app connections that ended. So the database is asked instead. Every
     * table carrying a `client_id` is a thing the practice holds about a person, and each one is named
     * here with the export key that carries it or with the reason it is not carried. A new table with no
     * entry fails this test, which is the only way the contract line stays true.
     */
    @Test
    void every_table_about_a_person_is_either_exported_or_named_here() throws Exception {
        var carried = Map.ofEntries(
                Map.entry("clients", "client"), Map.entry("intakes", "intake"),
                Map.entry("sessions", "sessions"), Map.entry("notes", "notes"),
                Map.entry("homework", "homework"), Map.entry("consents", "consents"),
                Map.entry("measures", "measures"), Map.entry("checkins", "checkins"),
                Map.entry("journal_entries", "journal"), Map.entry("goals", "goals"),
                Map.entry("habits", "habits"), Map.entry("safety_plans", "safety_plan"),
                Map.entry("documents", "documents"), Map.entry("payments", "payments"),
                Map.entry("session_packages", "packages"), Map.entry("appointments", "appointments"),
                Map.entry("messages", "messages"), Map.entry("method_runs", "method_runs"),
                Map.entry("client_apps", "apps"), Map.entry("access_log", "access_log"),
                Map.entry("appointment_change_requests", "change_requests"),
                Map.entry("product_feedback", "feedback"));
        // rows that hang off something already exported, or that are not the person's own data
        var derived = java.util.Set.of(
                "goal_updates",          // inside a goal
                "habit_checks",          // inside a habit, as `checks`
                "method_run_steps",      // inside a method run, as the homework it created
                "client_access",         // the magic links themselves: credentials, not data
                "person_merge_codes",    // a pairing code, alive for minutes
                "person_links",          // who is the same person across practices — never read across cards
                "ai_usage",              // what a generation cost us, not what a person wrote
                // which of the day's words a person kept or waved away. Deliberately NOT in the therapist's
                // download: the screen promises it goes nowhere a therapist reads. It is in the client's own
                // copy (`/api/portal/{token}/export`), and QuoteTest holds that.
                "quote_reactions");

        long c = client("Оксана");
        var keys = new java.util.ArrayList<String>();
        get("/api/clients/" + c + "/export").body().propertyNames().forEach(keys::add);

        var tables = new java.util.ArrayList<String>();
        try (var conn = dataSource.getConnection(); var st = conn.createStatement();
             var rs = st.executeQuery("select table_name from information_schema.columns"
                     + " where table_schema = 'public' and column_name = 'client_id' order by table_name")) {
            while (rs.next()) tables.add(rs.getString(1));
        }
        assertThat(tables).as("the schema has tables about a person").isNotEmpty();

        var forgotten = new java.util.ArrayList<String>();
        for (String table : tables) {
            if (derived.contains(table)) continue;
            String key = carried.get(table);
            if (key == null) { forgotten.add(table + " (no entry in this test)"); continue; }
            if (!keys.contains(key)) forgotten.add(table + " -> missing key " + key);
        }
        assertThat(forgotten).as("tables about a person that the export does not carry").isEmpty();
    }

    @Test
    void unknown_api_path_is_json_404_and_index_is_html() throws Exception {
        Res r = get("/api/nope");
        assertThat(r.status()).isEqualTo(404);
        assertThat(r.str("detail")).isEqualTo("not found");
        var res = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/")).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).contains("src/main.tsx");
        // React Router routes serve index.html as well
        var deep = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/clients/12/sessions/3")).andReturn().getResponse();
        assertThat(deep.getStatus()).isEqualTo(200);
        assertThat(deep.getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).contains("src/main.tsx");
        assertThat(call(HttpMethod.GET, "/api/health", null, null).str("status")).isEqualTo("ok");
    }
}
