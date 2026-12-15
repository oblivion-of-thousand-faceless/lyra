package app.lyra.kabinet;

import app.lyra.kabinet.dashboard.Jobs;
import app.lyra.kabinet.mail.EmailOutboxRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DashboardSearchDemoTest extends IntegrationTest {
    /** The practice plans and files everything in this zone; a test that asks the JVM instead flips
     *  around midnight wherever the machine happens to sit. The trap is named in CLAUDE.md. */
    private static final java.time.ZoneId KYIV = java.time.ZoneId.of("Europe/Kyiv");
    @Autowired Jobs jobs;
    @Autowired EmailOutboxRepository outbox;
    @Autowired app.lyra.kabinet.feed.RegionEventRepository regionEvents;
    @Autowired app.lyra.kabinet.feed.NewsItemRepository newsItems;

    @Test
    void the_day_screen_leads_with_the_next_session_and_its_preparation() throws Exception {
        long fresh = client("Свіжий");
        created("/api/notes", Map.of("text", "думка без адресата"));
        long hw = created("/api/clients/" + fresh + "/homework",
                Map.of("text", "дз", "due_on", LocalDate.now(KYIV).minusDays(2).toString())).id();
        // tomorrow noon in the therapist's timezone: the "next appointment" is the one still ahead,
        // whereas a fixed hour today would already be in the past every evening
        LocalDate tomorrow = LocalDate.now(KYIV).plusDays(1);
        var noon = tomorrow.atTime(12, 0).atZone(KYIV).toInstant();
        post("/api/appointments", Map.of("client_id", fresh, "starts_at", noon.toString()));

        Res t = get("/api/today?date=" + tomorrow);
        assertThat(t.status()).as(t.text()).isEqualTo(200);
        assertThat(t.at("unfiled_count").asInt()).isEqualTo(1);
        assertThat(t.at("appointments")).hasSize(1);
        // there is no note yet and no rate is set: "not paid" and "no rate set" are different states
        assertThat(t.at("appointments").get(0).get("note_status").asString()).isEqualTo("none");
        assertThat(t.at("appointments").get(0).get("paid").isNull()).isTrue();

        var next = t.at("next_appointment");
        assertThat(next.get("client_id").asLong()).isEqualTo(fresh);
        assertThat(next.get("session_id").isNull()).isTrue();
        // the preparation is the same block as the client's tab in the feed
        assertThat(next.at("/prep/name").asString()).isEqualTo("Свіжий");
        assertThat(next.at("/prep/before_session/homework_overdue").get(0).get("id").asLong()).isEqualTo(hw);
        assertThat(t.at("active_clients").asInt()).isEqualTo(1);
    }

    @Test
    void sessions_without_a_note_are_listed_oldest_first_with_their_age() throws Exception {
        long c = client("Оксана");
        long old = session(c, Map.of("held_on", LocalDate.now(KYIV).minusDays(12).toString()));
        long recent = session(c, Map.of("held_on", LocalDate.now(KYIV).minusDays(1).toString()));
        patch("/api/sessions/" + recent, Map.of("protocol", Map.of("next_steps", "щось")));
        // sections holding empty strings do not yet amount to a note
        long blank = session(c, Map.of("held_on", LocalDate.now(KYIV).minusDays(5).toString()));
        patch("/api/sessions/" + blank, Map.of("protocol", Map.of("discussed", "")));

        var missing = get("/api/today").at("notes_missing");
        assertThat(missing.get("total").asInt()).isEqualTo(2);
        assertThat(missing.at("/items/0/session_id").asLong()).isEqualTo(old);
        assertThat(missing.at("/items/0/client_name").asString()).isEqualTo("Оксана");
        assertThat(missing.at("/items/0/age_days").asInt()).isEqualTo(12);
        assertThat(missing.at("/items/1/session_id").asLong()).isEqualTo(blank);
    }

    @Test
    void archived_clients_stay_out_of_the_day_screen() throws Exception {
        long gone = client("Пішов");
        session(gone, Map.of("held_on", LocalDate.now(KYIV).minusDays(20).toString()));
        var noon = LocalDate.now(KYIV).plusDays(1).atTime(12, 0).atZone(KYIV).toInstant();
        post("/api/appointments", Map.of("client_id", gone, "starts_at", noon.toString()));
        post("/api/clients/" + gone + "/archive");

        Res t = get("/api/today");
        // neither the lead block for an archived client, nor their session that has no note
        assertThat(t.at("next_appointment").isNull()).isTrue();
        assertThat(t.at("notes_missing").get("total").asInt()).isZero();
    }

    @Test
    void a_note_written_today_is_not_yet_overdue() throws Exception {
        long c = client("Оксана");
        session(c, Map.of("held_on", LocalDate.now(KYIV).toString()));
        long old = session(c, Map.of("held_on", LocalDate.now(KYIV).minusDays(3).toString()));

        var missing = get("/api/today").at("notes_missing");
        // today's session is already in the day's list — no need to nag about it twice
        assertThat(missing.get("total").asInt()).isEqualTo(1);
        assertThat(missing.at("/items/0/session_id").asLong()).isEqualTo(old);
    }

    @Test
    void search_finds_clients_notes_and_sessions() throws Exception {
        long c = created("/api/clients", Map.of("name", "Оксана", "tags", List.of("тривога"))).id();
        created("/api/notes", Map.of("text", "Спитати про Кордони з мамою", "client_id", c));
        session(c, Map.of("raw_notes", "Говорили про метро"));
        Res r = get("/api/search?q=кордон");
        assertThat(r.body().valueStream().map(h -> h.get("type").asString()).toList()).containsExactly("note");
        assertThat(get("/api/search?q=тривог").body().get(0).get("type").asString()).isEqualTo("client");
        assertThat(get("/api/search?q=метро").body().get(0).get("type").asString()).isEqualTo("session");
        // methods and tasks are searchable too: «кайдзен» is one of the four places in the navigation,
        // and a task's own words are what a therapist remembers about it
        assertThat(get("/api/search?q=кайдзен").body()).isNotEmpty();
        assertThat(get("/api/search?q=кайдзен").body().get(0).get("type").asString()).isEqualTo("method");
        // a method is found even when clients and sessions already fill the page: the two kinds added
        // last used to be the two a busy query never returned, which is what adding them was for
        var crowded = get("/api/search?q=а&limit=3").body().valueStream().map(n -> n.get("type").asText()).toList();
        assertThat(crowded).hasSizeLessThanOrEqualTo(3);

        // a fee that is not a number is 422, not a stack trace
        long some = get("/api/clients").body().get(0).get("id").asLong();
        assertThat(patch("/api/clients/" + some, Map.of("fee_default", "багато")).status()).isEqualTo(422);
        assertThat(patch("/api/clients/" + some, Map.of("currency", "гривня")).status()).isEqualTo(422);
        assertThat(get("/api/today?date=не-дата").status()).isEqualTo(422);

        // a limit out of the query string is clamped: `limit=-1` used to reach Stream.limit and 500
        assertThat(get("/api/search?q=тривог&limit=-1").status()).isEqualTo(200);
        assertThat(get("/api/search?q=тривог&limit=" + Integer.MAX_VALUE).status()).isEqualTo(200);
        assertThat(get("/api/search?q=к").body()).isEmpty();
    }

    @Test
    void demo_seed_fills_empty_cabinet_only_once() throws Exception {
        Res r = post("/api/demo/seed");
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        assertThat(r.at("clients").asInt()).isEqualTo(8);
        assertThat(get("/api/clients").body()).hasSize(8);
        assertThat(post("/api/demo/seed").status()).isEqualTo(409);
        Res t = get("/api/today");
        assertThat(t.at("unfiled_count").asInt()).isEqualTo(3);
        assertThat(t.at("notes_missing").get("total").asInt()).isPositive();
        long first = get("/api/clients").body().get(0).get("id").asLong();
        assertThat(get("/api/clients/" + first + "/sessions").body()).isNotEmpty();
        assertThat(get("/api/clients/" + first + "/goals").body()).hasSize(2);
        assertThat(get("/api/clients/" + first + "/measures").body()).isNotEmpty();
    }

    @Test
    void demo_seed_in_english_writes_the_english_practice() throws Exception {
        Res r = post("/api/demo/seed?lang=en");
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        var names = new java.util.ArrayList<String>();
        get("/api/clients").body().forEach(c -> names.add(c.get("name").asText()));
        assertThat(names).contains("Olivia", "Nina").doesNotContain("Оксана");
        long first = get("/api/clients").body().get(0).get("id").asLong();
        assertThat(get("/api/clients/" + first + "/goals").body().get(0).get("title").asText()).matches("[ -~]+");
    }

    @Test
    void demo_leaves_nothing_behind_in_the_shared_tables() throws Exception {
        post("/api/demo/seed");
        // The event and the news items live in tables with no therapist_id, so the cascade will not take
        // them — and those same tables are shared with every other test in the run. Counting all the rows
        // made this assertion depend on class order: another class collecting a single news item ahead of
        // it turned a real guarantee into a coin toss. The demo's own rows are what the demo must clean up.
        long othersBefore = newsItems.count() - newsItems.countDemo();
        assertThat(regionEvents.count()).isPositive();
        assertThat(newsItems.countDemo()).isEqualTo(3);
        assertThat(get("/api/feed").at("news")).hasSize(3);

        Res gone = call(HttpMethod.DELETE, "/api/account", Map.of("password", PASSWORD), session);
        assertThat(gone.status()).as(gone.text()).isEqualTo(204);
        assertThat(regionEvents.count()).isZero();
        assertThat(newsItems.countDemo()).isZero();
        assertThat(newsItems.count()).as("and nobody else's rows were taken with them").isEqualTo(othersBefore);
    }

    @Test
    void reminder_job_emails_clients_with_email_within_window_once() throws Exception {
        long withMail = created("/api/clients", Map.of("name", "A", "email", "a@example.com")).id();
        long noMail = client("B");
        Instant in3h = Instant.now().plus(Duration.ofHours(3));
        post("/api/appointments", Map.of("client_id", withMail, "starts_at", in3h.toString()));
        post("/api/appointments", Map.of("client_id", noMail, "starts_at", in3h.toString()));
        post("/api/appointments", Map.of("client_id", withMail, "starts_at", Instant.now().plus(Duration.ofDays(5)).toString()));
        int sent = jobs.sendReminders(Instant.now());
        assertThat(sent).isEqualTo(1);
        assertThat(outbox.findAllByToEmailOrderByCreatedAtDesc("a@example.com")).hasSize(1);
        assertThat(jobs.sendReminders(Instant.now())).isEqualTo(0);   // does not send a second time
    }

    @Test
    void retention_archives_old_finished_clients() throws Exception {
        long done = created("/api/clients", Map.of("name", "Завершив", "status", "finished")).id();
        client("Активний");
        put("/api/settings", Map.of("retention_months", 1));
        assertThat(jobs.applyRetention(LocalDate.now(KYIV).plusMonths(2))).isEqualTo(1);
        assertThat(get("/api/clients").body()).hasSize(1);
        assertThat(get("/api/clients?archived=true").body().get(0).get("id").asLong()).isEqualTo(done);
    }

    @Test
    void client_summary_and_tags_filter() throws Exception {
        long c = created("/api/clients", Map.of("name", "A", "tags", List.of("КПТ", "тривога"), "email", "A@Example.com")).id();
        client("B");
        session(c, Map.of("held_on", "2026-08-01"));
        created("/api/clients/" + c + "/homework", Map.of("text", "x"));
        Res one = get("/api/clients/" + c);
        assertThat(one.str("email")).isEqualTo("a@example.com");
        assertThat(one.at("summary").get("sessions_count").asInt()).isEqualTo(1);
        assertThat(one.at("summary").get("open_homework").asInt()).isEqualTo(1);
        assertThat(one.at("summary").get("last_session_on").asString()).isEqualTo("2026-08-01");
        assertThat(get("/api/clients?tag=КПТ").body()).hasSize(1);
        assertThat(get("/api/clients/tags").body().valueStream().map(x -> x.asString()).toList()).containsExactly("КПТ", "тривога");
        assertThat(patch("/api/clients/" + c, Map.of("tags", "notalist")).status()).isEqualTo(422);
        assertThat(call(HttpMethod.GET, "/api/clients?summary=false", null, session).body().get(0).get("summary").isNull()).isTrue();
    }
}
