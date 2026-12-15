package app.lyra.kabinet;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The client's side of the schedule: the policy that decides whether a tap moves a meeting or asks
 * for it to be moved, the block of sessions paid for, and what happens when the two sides of the
 * conversation are looking at different versions of the same meeting.
 */
class PortalScheduleTest extends IntegrationTest {
    /** The practice plans and counts by this calendar; the JVM's disagrees for an hour or two each night. */
    private static final java.time.ZoneId KYIV = java.time.ZoneId.of("Europe/Kyiv");

    private static final java.time.ZoneId PRACTICE = java.time.ZoneId.of("Europe/Kyiv");

    /**
     * A meeting at a fixed working hour, on the first day that still has one ahead of it.
     *
     * `Instant.now().plus(3h)` is the trap CLAUDE.md names: for the last three hours of every evening it
     * crosses midnight, and then the *day* screen legitimately does not show the meeting — five tests in
     * this class became a nightly coin toss. Rolling back onto «today at 23:00» only moved the coin toss
     * an hour later. So: ten in the morning, today if ten is still ahead, otherwise tomorrow — and the
     * day-screen assertions ask for that day by name rather than assuming it is this one.
     */
    private static Instant soonToday() {
        var now = java.time.ZonedDateTime.now(PRACTICE);
        var at = now.toLocalDate().atTime(10, 0).atZone(PRACTICE);
        if (!at.isAfter(now.plusHours(2))) at = at.plusDays(1);
        return at.toInstant();
    }

    /** The practice day the fixture above lands on, for `/api/today?date=`. */
    private static String soonDay() {
        return java.time.LocalDate.ofInstant(soonToday(), PRACTICE).toString();
    }

    private String link(long clientId) throws Exception {
        String url = post("/api/clients/" + clientId + "/access", Map.of()).str("url");
        return url.substring(url.lastIndexOf("/c/") + 3);
    }

    private Res p(HttpMethod m, String token, String path, Object body) throws Exception {
        return call(m, "/api/portal/" + token + path, body, null);
    }

    /** A time the practice actually works, taken from what the portal itself offers. */
    private Instant slot(String token, int nth) throws Exception {
        var slots = p(HttpMethod.GET, token, "/slots", null);
        assertThat(slots.status()).as(slots.text()).isEqualTo(200);
        return Instant.parse(slots.body().get(nth).asString());
    }

    private long appointment(long clientId, Instant startsAt) throws Exception {
        var made = post("/api/appointments", Map.of("client_id", clientId, "starts_at", startsAt.toString(), "duration_min", 50));
        assertThat(made.status()).as(made.text()).isEqualTo(201);
        return made.body().get(0).get("id").asLong();
    }

    @Test
    void inside_the_window_the_client_moves_the_meeting_and_outside_it_they_ask() throws Exception {
        long c = client("Ніна");
        String tok = link(c);
        // far enough away that the 24-hour window is still open, and an hour the practice works
        Instant far = slot(tok, 20);
        long a = appointment(c, far);

        var portal = p(HttpMethod.GET, tok, "", null);
        assertThat(portal.body().at("/schedule/self_change").asBoolean()).isTrue();
        assertThat(portal.body().at("/schedule/upcoming/0/can_change").asBoolean()).isTrue();
        assertThat(portal.body().at("/schedule/upcoming/0/self_change_until").isNull()).isFalse();

        Instant wanted = slot(tok, 25);
        var moved = p(HttpMethod.POST, tok, "/appointments/" + a + "/change",
                Map.of("kind", "reschedule", "proposed_at", wanted.toString(), "seen_starts_at", far.toString()));
        assertThat(moved.status()).as(moved.text()).isEqualTo(200);
        assertThat(moved.body().get("done").asBoolean()).as("inside the window it happens, it is not asked for").isTrue();

        // the therapist sees the new time, and nothing is waiting for them
        assertThat(get("/api/appointments/requests").body()).isEmpty();

        // now a meeting inside the window: the same call becomes a request
        Instant soonStart = soonToday();
        long soon = appointment(c, soonStart);
        Instant soonAt = Instant.parse(p(HttpMethod.GET, tok, "", null).body()
                .at("/schedule/upcoming").valueStream()
                .filter(n -> n.get("id").asLong() == soon).findFirst().orElseThrow()
                .get("starts_at").asString());
        var asked = p(HttpMethod.POST, tok, "/appointments/" + soon + "/change",
                Map.of("kind", "cancel", "seen_starts_at", soonAt.toString()));
        assertThat(asked.status()).as(asked.text()).isEqualTo(200);
        assertThat(asked.body().get("done").asBoolean()).isFalse();

        // a second tap must not make a second request
        var again = p(HttpMethod.POST, tok, "/appointments/" + soon + "/change",
                Map.of("kind", "cancel", "seen_starts_at", soonAt.toString()));
        assertThat(again.body().get("request_id").asLong()).isEqualTo(asked.body().get("request_id").asLong());
        assertThat(get("/api/appointments/requests").body()).hasSize(1);

        // and the therapist's answer applies it
        long rid = asked.body().get("request_id").asLong();
        var decided = post("/api/appointments/requests/" + rid + "/accept", Map.of());
        assertThat(decided.status()).as(decided.text()).isEqualTo(200);
        assertThat(decided.body().at("/appointment/status").asString()).isEqualTo("cancelled");
        assertThat(get("/api/appointments/requests").body()).isEmpty();
    }

    @Test
    void a_request_about_a_meeting_that_has_moved_is_refused_rather_than_applied() throws Exception {
        long c = client("Ігор");
        String tok = link(c);
        Instant soon = soonToday();
        long a = appointment(c, soon);
        Instant wanted = slot(tok, 10);

        // the client asks about the time they were shown
        var asked = p(HttpMethod.POST, tok, "/appointments/" + a + "/change",
                Map.of("kind", "reschedule", "proposed_at", wanted.toString(),
                        "seen_starts_at", soon.toString()));
        assertThat(asked.body().get("done").asBoolean()).isFalse();
        long rid = asked.body().get("request_id").asLong();

        // meanwhile the therapist moves it themselves
        patch("/api/appointments/" + a, Map.of("starts_at", soon.plus(Duration.ofDays(5)).toString()));
        // the request is now about a meeting that no longer exists, so it is closed, not applied
        assertThat(get("/api/appointments/requests").body()).isEmpty();
        var late = post("/api/appointments/requests/" + rid + "/accept", Map.of());
        assertThat(late.status()).isIn(409, 422);

        // and the client asking with a stale time is told so instead of moving something else
        var stale = p(HttpMethod.POST, tok, "/appointments/" + a + "/change",
                Map.of("kind", "cancel", "seen_starts_at", soon.toString()));
        assertThat(stale.status()).isEqualTo(409);
    }

    @Test
    void a_package_counts_what_the_calendar_says_and_never_a_stored_number() throws Exception {
        long c = client("Марія");
        String tok = link(c);
        long pack = post("/api/clients/" + c + "/packages", Map.of("total", 4, "note", "блок")).id();

        long a1 = appointment(c, Instant.now().minus(Duration.ofDays(7)));
        long a2 = appointment(c, Instant.now().plus(Duration.ofDays(7)));
        post("/api/appointments/" + a1 + "/package", Map.of("package_id", pack));
        post("/api/appointments/" + a2 + "/package", Map.of("package_id", pack));

        // nothing is used until a meeting is actually held
        assertThat(p(HttpMethod.GET, tok, "", null).body().at("/schedule/packages/0/used").asInt()).isZero();
        patch("/api/appointments/" + a1, Map.of("status", "held"));
        var after = p(HttpMethod.GET, tok, "", null);
        assertThat(after.body().at("/schedule/packages/0/used").asInt()).isEqualTo(1);
        assertThat(after.body().at("/schedule/packages/0/left").asInt()).isEqualTo(3);

        // a no-show counts too: the hour was held
        patch("/api/appointments/" + a2, Map.of("status", "no_show"));
        assertThat(p(HttpMethod.GET, tok, "", null).body().at("/schedule/packages/0/used").asInt()).isEqualTo(2);
    }

    @Test
    void a_meeting_that_happened_draws_from_the_block_without_being_told_to() throws Exception {
        long c = client("Соломія");
        String tok = link(c);
        post("/api/clients/" + c + "/packages", Map.of("total", 2, "note", ""));
        long a1 = appointment(c, Instant.now().minus(Duration.ofDays(3)));
        long a2 = appointment(c, Instant.now().minus(Duration.ofDays(2)));
        long a3 = appointment(c, Instant.now().minus(Duration.ofDays(1)));

        // nobody points a meeting at the block by hand: holding it is what draws from it
        patch("/api/appointments/" + a1, Map.of("status", "held"));
        patch("/api/appointments/" + a2, Map.of("status", "held"));
        var after = p(HttpMethod.GET, tok, "", null);
        assertThat(after.body().at("/schedule/packages/0/used").asInt()).isEqualTo(2);
        assertThat(after.body().at("/schedule/packages/0/left").asInt()).isZero();

        // and a block that has run out is not overdrawn
        patch("/api/appointments/" + a3, Map.of("status", "held"));
        assertThat(p(HttpMethod.GET, tok, "", null).body().at("/schedule/packages/0/used").asInt()).isEqualTo(2);
    }

    @Test
    void a_practice_can_switch_self_service_off_entirely() throws Exception {
        long c = client("Оксана");
        String tok = link(c);
        put("/api/settings", Map.of("portal_self_change", false));
        long a = appointment(c, slot(tok, 30));

        var portal = p(HttpMethod.GET, tok, "", null);
        assertThat(portal.body().at("/schedule/self_change").asBoolean()).isFalse();
        assertThat(portal.body().at("/schedule/upcoming/0/can_change").asBoolean()).isFalse();

        // even then the client is not stuck: the same call becomes a request
        Instant at = Instant.parse(portal.body().at("/schedule/upcoming/0/starts_at").asString());
        var asked = p(HttpMethod.POST, tok, "/appointments/" + a + "/change",
                Map.of("kind", "cancel", "seen_starts_at", at.toString()));
        assertThat(asked.body().get("done").asBoolean()).isFalse();
    }

    @Test
    void the_client_is_offered_hours_the_therapist_actually_has_free() throws Exception {
        long c = client("Соломія");
        String tok = link(c);
        var slots = p(HttpMethod.GET, tok, "/slots", null);
        assertThat(slots.status()).as(slots.text()).isEqualTo(200);
        assertThat(slots.body().size()).isGreaterThan(5);

        // an hour that is taken is simply absent — nothing says who or what fills it
        Instant first = slot(tok, 0);
        long a = appointment(c, first);
        var after = p(HttpMethod.GET, tok, "/slots", null);
        assertThat(after.text()).doesNotContain(first.toString());
        assertThat(after.text()).doesNotContain("Соломія");
        patch("/api/appointments/" + a, Map.of("status", "cancelled"));
        assertThat(p(HttpMethod.GET, tok, "/slots", null).text()).contains(first.toString());
    }

    @Test
    void an_ask_can_be_taken_back_before_anybody_answers_it() throws Exception {
        long c = client("Ігор");
        String tok = link(c);
        Instant soon = soonToday();
        long a = appointment(c, soon);
        var asked = p(HttpMethod.POST, tok, "/appointments/" + a + "/change",
                Map.of("kind", "cancel", "seen_starts_at", soon.toString()));
        long rid = asked.body().get("request_id").asLong();
        assertThat(get("/api/appointments/requests").body()).hasSize(1);

        assertThat(p(HttpMethod.DELETE, tok, "/appointments/requests/" + rid, null).status()).isEqualTo(204);
        assertThat(get("/api/appointments/requests").body()).isEmpty();
        // and the same ask can then be made again
        assertThat(p(HttpMethod.POST, tok, "/appointments/" + a + "/change",
                Map.of("kind", "cancel", "seen_starts_at", soon.toString())).status()).isEqualTo(200);
    }

    @Test
    void a_change_the_client_made_themselves_is_told_to_the_therapist() throws Exception {
        long c = client("Ніна");
        String tok = link(c);
        Instant far = slot(tok, 20);
        long a = appointment(c, far);
        var moved = p(HttpMethod.POST, tok, "/appointments/" + a + "/change",
                Map.of("kind", "reschedule", "proposed_at", slot(tok, 24).toString(),
                        "seen_starts_at", far.toString()));
        assertThat(moved.status()).as(moved.text()).isEqualTo(200);

        // nobody had to answer it, so it is not a request — but the calendar must not move in silence
        assertThat(get("/api/appointments/requests").body()).isEmpty();
        var today = get("/api/today?date=" + soonDay());
        assertThat(today.at("session_changes")).hasSize(1);
        assertThat(today.body().at("/session_changes/0/kind").asString()).isEqualTo("reschedule");

        post("/api/appointments/changes/seen", Map.of());
        assertThat(get("/api/today?date=" + soonDay()).at("session_changes")).isEmpty();
    }

    @Test
    void a_client_cannot_put_themselves_outside_the_practice_hours_or_on_a_taken_hour() throws Exception {
        long c = client("Ніна");
        String tok = link(c);
        // Far enough that the client is still allowed to move it themselves.
        //
        // A client may do that *until* N hours before the meeting, and N is at least 24 — the setting
        // refuses anything smaller. The eleventh free hour is the next working afternoon, which on a
        // day the practice does not work is about twenty-one hours away: inside the deadline in the
        // morning and outside it after two, so this test asked for «that hour is taken» before lunch
        // and got «I have filed a request» after it. Two working days out, and the branch under test
        // is the branch that runs, whatever the clock says.
        Instant ok = slot(tok, 30);
        long a = appointment(c, ok);

        // three in the morning on a Sunday is not an hour this practice works
        var night = ok.atZone(java.time.ZoneId.of("Europe/Kyiv")).withHour(3).withMinute(0).toInstant();
        var refused = p(HttpMethod.POST, tok, "/appointments/" + a + "/change",
                Map.of("kind", "reschedule", "proposed_at", night.toString(), "seen_starts_at", ok.toString()));
        assertThat(refused.status()).as(refused.text()).isEqualTo(422);

        // and an hour somebody else already has is refused rather than shared
        long other = client("Марія");
        Instant taken = slot(tok, 40);
        appointment(other, taken);
        var clash = p(HttpMethod.POST, tok, "/appointments/" + a + "/change",
                Map.of("kind", "reschedule", "proposed_at", taken.toString(), "seen_starts_at", ok.toString()));
        assertThat(clash.status()).as(clash.text()).isEqualTo(409);
    }

    @Test
    void a_setting_that_cannot_be_parsed_is_refused_rather_than_breaking_every_portal() throws Exception {
        long c = client("Оксана");
        String tok = link(c);
        // one save used to make every one of this therapist's client portals answer 500
        assertThat(put("/api/settings", Map.of("timezone", "Not/AZone")).status()).isEqualTo(422);
        assertThat(put("/api/settings", Map.of("work_end", "99:99")).status()).isEqualTo(422);
        assertThat(put("/api/settings", Map.of("work_start", "20:00", "work_end", "09:00")).status()).isEqualTo(422);
        assertThat(put("/api/settings", Map.of("work_days", java.util.List.of(0, 9))).status()).isEqualTo(422);
        assertThat(p(HttpMethod.GET, tok, "", null).status()).isEqualTo(200);
        assertThat(p(HttpMethod.GET, tok, "/slots", null).status()).isEqualTo(200);
    }

    @Test
    void telling_us_something_is_broken_never_lands_in_the_therapy_conversation() throws Exception {
        long c = client("Денис");
        String tok = link(c);
        var sent = p(HttpMethod.POST, tok, "/feedback", Map.of("body", "кнопка не тисне", "page", "today"));
        assertThat(sent.status()).as(sent.text()).isEqualTo(201);
        // the conversation stays empty: this is a different relationship
        assertThat(p(HttpMethod.GET, tok, "/messages", null).body()).isEmpty();
    }

    /**
     * What a PATCH body may contain is whatever a caller sends, and two of those values used to be
     * parsed with no net at all: `Instant.parse` and a cast to `Number`. A typo answered 500, which
     * tells the caller their request was our fault.
     */
    @Test
    void a_bad_value_in_a_patch_is_refused_rather_than_crashing() throws Exception {
        long c = client("Ніна");
        long a = appointment(c, slot(link(c), 20));

        assertThat(patch("/api/appointments/" + a, Map.of("starts_at", "завтра")).status()).isEqualTo(422);
        assertThat(patch("/api/appointments/" + a, Map.of("duration_min", "50")).status())
                .as("a number sent as a string is still a number a person meant").isEqualTo(200);
        assertThat(patch("/api/appointments/" + a, Map.of("duration_min", "багато")).status()).isEqualTo(422);
    }

    /**
     * A free-hours list is a live occupancy map of somebody's week. `change` refuses a client whose
     * work is over; handing them the calendar behind it was the same secret with one step removed.
     */
    @Test
    void when_the_work_is_over_the_calendar_behind_it_closes_too() throws Exception {
        long c = client("Ніна");
        String tok = link(c);
        assertThat(p(HttpMethod.GET, tok, "/slots", null).body()).isNotEmpty();

        post("/api/clients/" + c + "/close", Map.of("note", "", "plan", ""));
        var after = p(HttpMethod.GET, tok, "/slots", null);
        assertThat(after.status()).as(after.text()).isEqualTo(200);
        assertThat(after.body()).as("no hours, and no error that would say why").isEmpty();
    }

    /** The journal is the one unbounded column a link can write, and a link is the whole credential. */
    @Test
    void a_journal_entry_has_a_ceiling() throws Exception {
        String tok = link(client("Ніна"));
        assertThat(p(HttpMethod.POST, tok, "/journal", Map.of("text", "коротко")).status()).isEqualTo(201);
        assertThat(p(HttpMethod.POST, tok, "/journal", Map.of("text", "я".repeat(20_001))).status()).isEqualTo(422);
    }

    /**
     * A therapist with the request open in two tabs. Accepting locks the therapist's row and the
     * appointment carries a version; declining used to do neither, so both answers committed — the
     * meeting moved while the screen said it had been refused.
     */
    @Test
    void one_request_gets_one_answer() throws Exception {
        long c = client("Ніна");
        String tok = link(c);
        Instant soon = soonToday();
        long a = appointment(c, soon);
        Instant seen = Instant.parse(p(HttpMethod.GET, tok, "", null).body()
                .at("/schedule/upcoming").valueStream()
                .filter(n -> n.get("id").asLong() == a).findFirst().orElseThrow()
                .get("starts_at").asString());

        var asked = p(HttpMethod.POST, tok, "/appointments/" + a + "/change",
                Map.of("kind", "cancel", "seen_starts_at", seen.toString()));
        long r = asked.body().get("request_id").asLong();
        assertThat(r).as("the saved row carries its own id").isPositive();

        // Both answers at once, from two threads — the name of this test says "two tabs" and it used to
        // make the two calls one after the other, where the plain `status != pending` check is enough. The
        // lock and the version are what hold when they overlap, and nothing exercised that.
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        var go = new java.util.concurrent.CountDownLatch(1);
        var accept = pool.submit(() -> { go.await(); return post("/api/appointments/requests/" + r + "/accept", Map.of()).status(); });
        var decline = pool.submit(() -> { go.await(); return post("/api/appointments/requests/" + r + "/decline", Map.of()).status(); });
        go.countDown();
        int one = accept.get(20, java.util.concurrent.TimeUnit.SECONDS);
        int two = decline.get(20, java.util.concurrent.TimeUnit.SECONDS);
        pool.shutdown();

        assertThat(List.of(one, two)).as("exactly one of the two answers is applied: %s and %s", one, two)
                .filteredOn(x -> x == 200).hasSize(1);
        assertThat(List.of(one, two)).filteredOn(x -> x == 200).hasSize(1);
        int refused = one == 200 ? two : one;
        assertThat(refused).as("the loser is a conflict, never a server error").isIn(409, 422);

        // and the request itself ends in exactly one state, matching whichever answer won
        String status = get("/api/appointments/requests").body().valueStream()
                .filter(n -> n.get("id").asLong() == r).findFirst()
                .map(n -> n.get("status").asString()).orElse("gone");
        assertThat(status).isIn("accepted", "declined", "gone");
    }

    /**
     * The commonest thing anybody asks is to move a meeting *later*. A total ceiling of forty hours
     * meant the list of free times ran out two working days from now — before the meeting being
     * moved — so "next week" could not be proposed at all, and the day pager opened on a Monday
     * three weeks before the appointment it was trying to change.
     */
    @Test
    void the_free_hours_reach_past_the_meeting_being_moved() throws Exception {
        long c = client("Ніна");
        String tok = link(c);
        var slots = p(HttpMethod.GET, tok, "/slots", null);
        assertThat(slots.status()).as(slots.text()).isEqualTo(200);

        var days = new java.util.TreeSet<String>();
        slots.body().valueStream().forEach(n -> days.add(n.asString().substring(0, 10)));
        assertThat(days).as("three weeks of a five-day week is around fifteen days").hasSizeGreaterThan(9);
        assertThat(days.last()).isGreaterThan(java.time.LocalDate.now(KYIV).plusDays(7).toString());
    }

    /** A question from a card that has been archived is not a question anybody is going to answer. */
    @Test
    void a_request_from_an_archived_card_leaves_the_day_screen() throws Exception {
        long c = client("Ніна");
        String tok = link(c);
        Instant soon = soonToday();
        long a = appointment(c, soon);
        Instant seen = Instant.parse(p(HttpMethod.GET, tok, "", null).body()
                .at("/schedule/upcoming").valueStream()
                .filter(n -> n.get("id").asLong() == a).findFirst().orElseThrow()
                .get("starts_at").asString());
        var asked = p(HttpMethod.POST, tok, "/appointments/" + a + "/change",
                Map.of("kind", "cancel", "seen_starts_at", seen.toString()));
        assertThat(asked.status()).as(asked.text()).isEqualTo(200);
        assertThat(get("/api/today?date=" + soonDay()).at("session_requests")).hasSize(1);

        assertThat(get("/api/today?date=" + soonDay()).at("appointments")).hasSize(1);

        assertThat(post("/api/clients/" + c + "/archive").status()).isIn(200, 204);
        var after = get("/api/today?date=" + soonDay());
        assertThat(after.at("session_requests")).isEmpty();
        assertThat(after.at("appointments")).as("an archived card takes its meetings off the day too").isEmpty();

        // …and off the grid, while one client's own card still shows everything when asked by id
        var week = get("/api/appointments?from=" + soon.minus(Duration.ofDays(1))
                + "&to=" + soon.plus(Duration.ofDays(1)));
        assertThat(week.body()).isEmpty();
        assertThat(get("/api/appointments?client_id=" + c + "&from=" + soon.minus(Duration.ofDays(1))
                + "&to=" + soon.plus(Duration.ofDays(1))).body()).hasSize(1);
    }
}
