package app.lyra.kabinet;

import app.lyra.kabinet.measure.Instruments;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoalMeasureCheckinTest extends IntegrationTest {

    private String link(long clientId) throws Exception {
        String url = post("/api/clients/" + clientId + "/access", Map.of()).str("url");
        return url.substring(url.lastIndexOf("/c/") + 3);
    }

    @Test
    void goals_with_progress_from_sessions() throws Exception {
        long c = client("A");
        Res g = created("/api/clients/" + c + "/goals", Map.of("title", "Спати до півночі", "target_on", "2026-12-01"));
        assertThat(g.str("status")).isEqualTo("active");
        assertThat(g.at("last_score").isNull()).isTrue();
        long s = session(c, null);
        assertThat(post("/api/goals/" + g.id() + "/updates", Map.of("score", 4, "session_id", s)).status()).isEqualTo(201);
        Res after = post("/api/goals/" + g.id() + "/updates", Map.of("score", 7, "note", "краще"));
        assertThat(after.at("last_score").asInt()).isEqualTo(7);
        assertThat(after.at("updates")).hasSize(2);
        assertThat(post("/api/goals/" + g.id() + "/updates", Map.of("score", 11)).status()).isEqualTo(422);
        Res closed = patch("/api/goals/" + g.id(), Map.of("status", "achieved"));
        assertThat(closed.str("closed_at")).isNotNull();
        assertThat(post("/api/clients/" + c + "/goals", Map.of("title", " ")).status()).isEqualTo(422);
        long other = client("B");
        long sb = session(other, null);
        assertThat(post("/api/goals/" + g.id() + "/updates", Map.of("score", 1, "session_id", sb)).status()).isEqualTo(422);
    }

    @Test
    void instruments_are_public_and_scoring_bands_and_risk_work() throws Exception {
        Res r = call(HttpMethod.GET, "/api/instruments", null, null);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.body().valueStream().map(i -> i.get("code").asString()).toList()).containsExactly("phq9", "gad7", "wellbeing");
        var scored = Instruments.score(Instruments.PHQ9, List.of(1, 1, 1, 1, 1, 1, 1, 1, 0));
        assertThat(scored.score()).isEqualTo(8);
        assertThat(scored.band()).isEqualTo("mild");
        assertThat(scored.risk()).isFalse();
        assertThat(Instruments.score(Instruments.PHQ9, List.of(2, 2, 2, 2, 2, 2, 2, 2, 1)).risk()).isTrue();
        assertThat(Instruments.score(Instruments.GAD7, List.of(3, 3, 3, 3, 3, 0, 0)).band()).isEqualTo("severe");
        assertThatThrownBy(() -> Instruments.score(Instruments.GAD7, List.of(1, 2))).hasMessageContaining("expected 7");
        assertThatThrownBy(() -> Instruments.score(Instruments.GAD7, List.of(4, 0, 0, 0, 0, 0, 0))).hasMessageContaining("out of range");
    }

    @Test
    void therapist_enters_measure_directly_and_risk_item_raises_client_risk() throws Exception {
        long c = client("A");
        Res m = created("/api/clients/" + c + "/measures", Map.of("instrument", "phq9", "answers", List.of(3, 3, 3, 3, 3, 3, 3, 3, 2)));
        assertThat(m.at("score").asInt()).isEqualTo(26);
        assertThat(m.str("band")).isEqualTo("severe");
        assertThat(m.at("risk_flag").asBoolean()).isTrue();
        assertThat(m.str("filled_by")).isEqualTo("therapist");
        assertThat(get("/api/clients/" + c).str("risk_level")).isEqualTo("high");
        assertThat(post("/api/clients/" + c + "/measures", Map.of("instrument", "nope")).status()).isEqualTo(422);
    }

    @Test
    void client_fills_requested_measure_in_portal_once() throws Exception {
        long c = client("A");
        Res req = created("/api/clients/" + c + "/measures", Map.of("instrument", "gad7"));
        assertThat(req.at("filled_at").isNull()).isTrue();
        String token = link(c);
        Res portal = call(HttpMethod.GET, "/api/portal/" + token, null, null);
        assertThat(portal.at("pending_measures")).hasSize(1);
        Res filled = call(HttpMethod.POST, "/api/portal/" + token + "/measures/" + req.id(), Map.of("answers", List.of(1, 1, 1, 1, 1, 1, 1)), null);
        assertThat(filled.status()).as(filled.text()).isEqualTo(200);
        assertThat(filled.at("score").asInt()).isEqualTo(7);
        assertThat(filled.str("filled_by")).isEqualTo("client");
        assertThat(call(HttpMethod.POST, "/api/portal/" + token + "/measures/" + req.id(), Map.of("answers", List.of(1, 1, 1, 1, 1, 1, 1)), null).status()).isEqualTo(409);
        assertThat(call(HttpMethod.GET, "/api/portal/" + token, null, null).at("pending_measures")).isEmpty();
        assertThat(get("/api/clients/" + c + "/measures").body()).hasSize(1);
        assertThat(get("/api/clients/" + c).at("summary").get("last_measure_score").asInt()).isEqualTo(7);
    }

    @Test
    void client_checkins_and_homework_reflection_visible_to_therapist() throws Exception {
        long c = client("A");
        long hw = created("/api/clients/" + c + "/homework", Map.of("text", "щоденник")).id();
        String token = link(c);
        Res ch = call(HttpMethod.POST, "/api/portal/" + token + "/checkins", Map.of("mood", 4, "note", "краще"), null);
        assertThat(ch.status()).isEqualTo(201);
        assertThat(call(HttpMethod.POST, "/api/portal/" + token + "/checkins", Map.of("mood", 9), null).status()).isEqualTo(422);
        assertThat(get("/api/clients/" + c + "/checkins").body()).hasSize(1);
        assertThat(get("/api/clients/" + c).at("summary").get("last_mood").asInt()).isEqualTo(4);

        Res done = call(HttpMethod.POST, "/api/portal/" + token + "/homework/" + hw + "/toggle", Map.of("reflection", "вийшло 4 дні з 7"), null);
        assertThat(done.str("reflection")).isEqualTo("вийшло 4 дні з 7");
        Res mine = get("/api/clients/" + c + "/homework");
        assertThat(mine.body().get(0).get("reflection").asString()).isEqualTo("вийшло 4 дні з 7");
        assertThat(mine.body().get(0).get("done_by").asString()).isEqualTo("client");
    }
}
