package app.lyra.kabinet;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Portal v3: habits, the client's own goals, the journal, the safety plan, mood tags — everything the client does
 * shows up in the therapist's client record (private entries aside), and the attention rules on "Today" react to it.
 */
class PortalV3Test extends IntegrationTest {
    private String link(long clientId) throws Exception {
        String url = post("/api/clients/" + clientId + "/access", Map.of()).str("url");
        return url.substring(url.lastIndexOf("/c/") + 3);
    }

    private Res p(HttpMethod m, String token, String path, Object body) throws Exception {
        return call(m, "/api/portal/" + token + path, body, null);
    }

    /** The practice's own date: the portal takes a day from the device, but only one either side of it. */
    private static final String TODAY = LocalDate.now(java.time.ZoneId.of("Europe/Kyiv")).toString();

    @Test
    void habits_and_goals_belong_to_the_method_app_and_never_reach_the_portal() throws Exception {
        long c = client("Оксана");
        String tok = link(c);
        // the therapist may still keep habits and goals on the client's card in their own cabinet
        Res h = post("/api/clients/" + c + "/habits", Map.of("title", "Прогулянка", "icon", "🚶", "days_per_week", 5));
        assertThat(h.status()).as(h.text()).isEqualTo(201);
        long hidden = created("/api/clients/" + c + "/goals", Map.of("title", "ПРИХОВАНА ЦІЛЬ")).id();
        created("/api/clients/" + c + "/goals", Map.of("title", "Спати краще", "visible_to_client", true));
        patch("/api/goals/" + hidden, Map.of("visible_to_client", true));

        // ...but the portal knows nothing about either: a habit that is not part of a method is not the
        // portal's business, and goals are the method app's parish entirely (Taras, 2026-09-19)
        Res portal = p(HttpMethod.GET, tok, "?today=" + TODAY, null);
        assertThat(portal.at("habits")).isEmpty();
        assertThat(portal.body().has("goals")).isFalse();
        assertThat(portal.text()).doesNotContain("ПРИХОВАНА").doesNotContain("Спати краще").doesNotContain("Прогулянка");

        // and the client can no longer write either of them from the portal. Exactly 404/405, not
        // ">= 400": a 500 with a stack trace satisfied that, which is where a regression would hide.
        assertThat(p(HttpMethod.POST, tok, "/habits", Map.of("title", "Вода зранку", "days_per_week", 7)).status()).isIn(404, 405);
        assertThat(p(HttpMethod.POST, tok, "/goals", Map.of("title", "Гуляти щодня")).status()).isIn(404, 405);
        assertThat(p(HttpMethod.DELETE, tok, "/habits/" + h.id(), null).status()).isIn(404, 405);
        assertThat(get("/api/clients/" + c + "/habits").body()).hasSize(1);
        assertThat(get("/api/clients/" + c + "/goals").body()).hasSize(2);
    }

    @Test
    void journal_private_entries_are_invisible_to_therapist() throws Exception {
        long c = client("A");
        String tok = link(c);
        Res j = p(HttpMethod.POST, tok, "/journal", Map.of("kind", "journal", "text", "Публічний запис", "mood", 4, "tags", List.of("робота", "")));
        assertThat(j.status()).as(j.text()).isEqualTo(201);
        assertThat(j.at("tags")).hasSize(1);
        var fields = new HashMap<String, Object>();
        fields.put("situation", "Не відповіли");
        fields.put("thought", "Злиться");
        fields.put("intensity", 80);
        fields.put("intensity_after", 30);
        Res tr = p(HttpMethod.POST, tok, "/journal", Map.of("kind", "thought", "fields", fields));
        assertThat(tr.status()).as(tr.text()).isEqualTo(201);
        assertThat(tr.at("fields").get("intensity").asInt()).isEqualTo(80);
        Res priv = p(HttpMethod.POST, tok, "/journal", Map.of("text", "ТІЛЬКИ ДЛЯ МЕНЕ", "private_entry", true));
        assertThat(priv.status()).isEqualTo(201);
        assertThat(p(HttpMethod.POST, tok, "/journal", Map.of("text", "  ")).status()).isEqualTo(422);
        assertThat(p(HttpMethod.POST, tok, "/journal", Map.of("kind", "poem", "text", "x")).status()).isEqualTo(422);

        // the client sees all three; the therapist sees two, without the private one
        assertThat(p(HttpMethod.GET, tok, "", null).at("journal")).hasSize(3);
        Res mine = get("/api/clients/" + c + "/journal");
        assertThat(mine.body()).hasSize(2);
        assertThat(mine.text()).doesNotContain("ТІЛЬКИ ДЛЯ МЕНЕ");
        // the journal now shows in the client's feed, and private entries do not reach it either
        Res feed = get("/api/feed");
        assertThat(feed.at("clients").get(0).at("/since_last_session/journal")).hasSize(2);
        assertThat(feed.text()).doesNotContain("ТІЛЬКИ ДЛЯ МЕНЕ");

        // make an entry private after the fact, then delete it
        p(HttpMethod.PATCH, tok, "/journal/" + j.id(), Map.of("private", true));
        assertThat(get("/api/clients/" + c + "/journal").body()).hasSize(1);
        assertThat(p(HttpMethod.DELETE, tok, "/journal/" + tr.id(), null).status()).isEqualTo(204);
        assertThat(get("/api/clients/" + c + "/journal").body()).isEmpty();
    }

    @Test
    void safety_plan_roundtrip_and_attention_for_high_risk_without_plan() throws Exception {
        long c = client("A");
        patch("/api/clients/" + c, Map.of("risk_level", "high"));
        assertThat(get("/api/feed").at("clients").toString()).contains("safety_plan_missing");
        Res empty = get("/api/clients/" + c + "/safety-plan");
        assertThat(empty.at("filled").asBoolean()).isFalse();
        assertThat(empty.at("sections").propertyNames()).containsExactly("warning_signs", "coping", "people", "places", "professionals", "environment", "reasons");

        Res saved = put("/api/clients/" + c + "/safety-plan", Map.of("warning_signs", "Не сплю", "coping", "Дихання", "junk", "x"));
        assertThat(saved.status()).as(saved.text()).isEqualTo(200);
        assertThat(saved.at("filled").asBoolean()).isTrue();
        assertThat(saved.text()).doesNotContain("junk");
        // a partial update does not wipe the rest
        put("/api/clients/" + c + "/safety-plan", Map.of("people", "Оля"));
        Res again = get("/api/clients/" + c + "/safety-plan");
        assertThat(again.at("sections").get("coping").asString()).isEqualTo("Дихання");
        assertThat(again.at("sections").get("people").asString()).isEqualTo("Оля");
        assertThat(get("/api/feed").at("clients").toString()).doesNotContain("safety_plan_missing");

        String tok = link(c);
        Res portal = p(HttpMethod.GET, tok, "", null);
        assertThat(portal.at("safety_plan").get("sections").get("coping").asString()).isEqualTo("Дихання");
    }

    @Test
    void mood_tags_and_three_low_moods_raise_attention() throws Exception {
        long c = client("A");
        String tok = link(c);
        Res ch = p(HttpMethod.POST, tok, "/checkins", Map.of("mood", 2, "note", "", "tags", List.of("сон", "робота")));
        assertThat(ch.status()).as(ch.text()).isEqualTo(201);
        assertThat(ch.at("tags")).hasSize(2);
        assertThat(get("/api/feed").at("clients").toString()).doesNotContain("mood_low");
        p(HttpMethod.POST, tok, "/checkins", Map.of("mood", 1));
        p(HttpMethod.POST, tok, "/checkins", Map.of("mood", 2));
        var att = get("/api/feed").at("clients").toString();
        assertThat(att).contains("mood_low");
        assertThat(get("/api/clients/" + c + "/checkins").body().get(0).get("tags").get(0).asString()).isEqualTo("сон");
    }

    @Test
    void portal_stats_count_active_days() throws Exception {
        long c = client("A");
        long hw = created("/api/clients/" + c + "/homework", Map.of("text", "x")).id();
        String tok = link(c);
        p(HttpMethod.POST, tok, "/homework/" + hw + "/toggle", null);
        p(HttpMethod.POST, tok, "/checkins", Map.of("mood", 4));
        Res portal = p(HttpMethod.GET, tok, "", null);
        assertThat(portal.at("stats").get("tasks_done").asInt()).isEqualTo(1);
        assertThat(portal.at("stats").get("active_days_30").asInt()).isEqualTo(1);
        // no streak and no habit rate in the portal any more: both were removed on purpose
        assertThat(portal.body().get("stats").has("streak")).isFalse();
        assertThat(portal.body().get("stats").has("habits_rate")).isFalse();
    }

    @Test
    void a_checkin_can_be_taken_back_and_what_was_filled_in_comes_with_a_score() throws Exception {
        long c = client("A");
        String tok = link(c);
        Res made = p(HttpMethod.POST, tok, "/checkins", Map.of("mood", 2, "note", "важкий день"));
        assertThat(made.status()).as(made.text()).isEqualTo(201);
        assertThat(p(HttpMethod.GET, tok, "", null).at("checkins")).hasSize(1);

        // a tap that cannot be undone teaches a person to under-report rather than to correct themselves
        assertThat(p(HttpMethod.DELETE, tok, "/checkins/" + made.id(), null).status()).isEqualTo(204);
        assertThat(p(HttpMethod.GET, tok, "", null).at("checkins")).isEmpty();
        assertThat(p(HttpMethod.DELETE, tok, "/checkins/" + made.id(), null).status()).isEqualTo(404);

        // a questionnaire the client filled in comes back with its score — their own trajectory is theirs
        long m = created("/api/clients/" + c + "/measures", Map.of("instrument", "phq9")).id();
        var answers = new java.util.ArrayList<Integer>();
        for (int i = 0; i < 9; i++) answers.add(1);
        Res filled = p(HttpMethod.POST, tok, "/measures/" + m, Map.of("answers", answers));
        assertThat(filled.status()).as(filled.text()).isEqualTo(200);
        Res portal = p(HttpMethod.GET, tok, "", null);
        assertThat(portal.at("measures")).hasSize(1);
        assertThat(portal.body().at("/measures/0/score").asInt()).isEqualTo(9);
        assertThat(portal.body().at("/measures/0/instrument").asString()).isEqualTo("phq9");
        // the risk flag is the therapist's cue to act, never a verdict the client reads alone
        assertThat(portal.body().at("/measures/0").has("risk_flag")).isFalse();
        assertThat(portal.at("pending_measures")).isEmpty();
    }

    /**
     * Every hour in the portal was planned in the practice's zone, and the browser's is only a guess.
     * Without this a client in Warsaw read «12:30» for the meeting a therapist in Kyiv had made at
     * 13:30 — and the therapist could not discover it, because opening the client's own link in their
     * own browser inherited their zone from the cabinet.
     */
    @Test
    void the_portal_carries_the_practice_zone() throws Exception {
        long c = client("Ніна");
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String token = url.substring(url.lastIndexOf("/c/") + 3);
        assertThat(call(HttpMethod.GET, "/api/portal/" + token, null, null).str("zone")).isEqualTo("Europe/Kyiv");

        call(HttpMethod.PUT, "/api/settings", Map.of("timezone", "Europe/Warsaw"), session);
        assertThat(call(HttpMethod.GET, "/api/portal/" + token, null, null).str("zone")).isEqualTo("Europe/Warsaw");
    }

    /**
     * The device says which day it is on, within reason. It was believed absolutely, and `checkHabit`
     * bounds its target relative to that claim — so a client could date a habit tick 2019 or 2030, and
     * the forged rows rendered in the therapist's month grid and counted towards the adherence they read
     * before a session.
     */
    @Test
    void a_client_cannot_date_their_own_history_wherever_they_like() throws Exception {
        long c = client("Ніна");
        String tok = link(c);
        var kyiv = java.time.ZoneId.of("Europe/Kyiv");
        String today = LocalDate.now(kyiv).toString();

        // a day either side is a real time zone and is accepted
        assertThat(p(HttpMethod.GET, tok, "?today=" + LocalDate.now(kyiv).minusDays(1), null).status()).isEqualTo(200);
        assertThat(p(HttpMethod.GET, tok, "?today=" + LocalDate.now(kyiv).plusDays(1), null).status()).isEqualTo(200);

        // anything else is not
        assertThat(p(HttpMethod.GET, tok, "?today=2019-01-01", null).status()).isEqualTo(422);
        assertThat(p(HttpMethod.GET, tok, "?today=2030-01-01", null).status()).isEqualTo(422);
        assertThat(p(HttpMethod.GET, tok, "?today=" + today, null).status()).isEqualTo(200);
    }
}
