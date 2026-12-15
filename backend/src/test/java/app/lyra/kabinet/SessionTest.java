package app.lyra.kabinet;

import app.lyra.kabinet.session.HeuristicProtocol;
import app.lyra.kabinet.session.ProtocolService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SessionTest extends IntegrationTest {

    @Test
    void create_defaults_to_today_and_lists_newest_first() throws Exception {
        long c = client("Оксана");
        long s1 = session(c, Map.of("held_on", "2026-08-01"));
        Res s2 = created("/api/clients/" + c + "/sessions", Map.of());
        // in the practice's zone, not the JVM's: the two disagree for an hour or two every night
        assertThat(s2.str("held_on")).isEqualTo(LocalDate.now(java.time.ZoneId.of("Europe/Kyiv")).toString());
        assertThat(s2.at("protocol").isNull()).isTrue();
        assertThat(s2.str("raw_notes")).isEqualTo("");
        var ids = get("/api/clients/" + c + "/sessions").body().valueStream().map(n -> n.get("id").asLong()).toList();
        assertThat(ids).containsExactly(s2.id(), s1);
    }

    @Test
    void missing_client_or_session_is_404_and_duration_bounded() throws Exception {
        assertThat(post("/api/clients/999999/sessions", Map.of()).status()).isEqualTo(404);
        assertThat(get("/api/sessions/999999").status()).isEqualTo(404);
        long c = client("A");
        assertThat(post("/api/clients/" + c + "/sessions", Map.of("duration_min", -5)).status()).isEqualTo(422);
        assertThat(post("/api/clients/" + c + "/sessions", Map.of("duration_min", 50)).status()).isEqualTo(201);
    }

    @Test
    void generate_without_key_uses_heuristic_and_keeps_raw() throws Exception {
        long c = client("Оксана");
        String raw = "Говорили про конфлікт з мамою. Стан: тривожна, погано спить.\n"
                + "Зміни: менше панічних атак, ніж минулого разу.\n"
                + "Гіпотеза: уникання як захист.\n"
                + "Далі: перевірити межі з мамою.\n"
                + "Домашка: щоденник тривоги 3 рази на день";
        long s = session(c, Map.of("raw_notes", raw));
        Res r = post("/api/sessions/" + s + "/protocol/generate");
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        assertThat(r.str("source")).isEqualTo("heuristic");
        assertThat(r.str("reason")).isEqualTo("no_key");
        var p = r.at("session").get("protocol");
        assertThat(p.get("discussed").asString()).contains("конфлікт з мамою");
        assertThat(p.get("state").asString()).contains("тривожна");
        assertThat(p.get("changes").asString()).contains("менше панічних");
        assertThat(p.get("hypotheses").asString()).contains("уникання");
        assertThat(p.get("next_steps").asString()).contains("межі з мамою");
        assertThat(p.get("homework_draft").asString()).contains("щоденник тривоги");
        assertThat(r.at("session").get("protocol_generated")).isEqualTo(p);
        assertThat(r.at("session").get("raw_notes").asString()).isEqualTo(raw);
        assertThat(r.at("session").get("protocol_source").asString()).isEqualTo("heuristic");
    }

    @Test
    void generate_with_empty_notes_is_422() throws Exception {
        long c = client("A");
        long s = session(c, null);
        assertThat(post("/api/sessions/" + s + "/protocol/generate").status()).isEqualTo(422);
    }

    @Test
    void generate_includes_notes_attached_to_session() throws Exception {
        long c = client("A");
        long s = session(c, null);
        long note = created("/api/notes", Map.of("text", "Гіпотеза: перфекціонізм")).id();
        Res a = post("/api/notes/" + note + "/attach", Map.of("client_id", c, "session_id", s));
        assertThat(a.status()).isEqualTo(200);
        assertThat(a.at("session_id").asLong()).isEqualTo(s);
        Res r = post("/api/sessions/" + s + "/protocol/generate");
        assertThat(r.at("session").get("protocol").get("hypotheses").asString()).contains("перфекціонізм");
    }

    @Test
    void note_cannot_be_attached_to_session_of_other_client() throws Exception {
        long a = client("A"), b = client("B");
        long s = session(b, null);
        long note = created("/api/notes", Map.of("text", "x")).id();
        assertThat(post("/api/notes/" + note + "/attach", Map.of("client_id", a, "session_id", s)).status()).isEqualTo(422);
    }

    @Test
    void regenerate_does_not_overwrite_edits_unless_asked() throws Exception {
        long c = client("A");
        long s = session(c, Map.of("raw_notes", "Говорили про роботу"));
        post("/api/sessions/" + s + "/protocol/generate");
        Res edited = patch("/api/sessions/" + s, Map.of("protocol", Map.of("discussed", "МОЯ ПРАВКА")));
        assertThat(edited.at("protocol").get("discussed").asString()).isEqualTo("МОЯ ПРАВКА");
        assertThat(edited.at("protocol").get("state").asString()).isEqualTo("");

        var again = post("/api/sessions/" + s + "/protocol/generate").at("session");
        assertThat(again.get("protocol").get("discussed").asString()).isEqualTo("МОЯ ПРАВКА");
        assertThat(again.get("protocol_generated").get("discussed").asString()).contains("роботу");

        var forced = post("/api/sessions/" + s + "/protocol/generate?overwrite=true").at("session");
        assertThat(forced.get("protocol").get("discussed").asString()).contains("роботу");
    }

    @Test
    void patch_raw_notes_keeps_protocol_and_validates_duration() throws Exception {
        long c = client("A");
        long s = session(c, Map.of("raw_notes", "a"));
        post("/api/sessions/" + s + "/protocol/generate");
        Res r = patch("/api/sessions/" + s, Map.of("raw_notes", "a b c"));
        assertThat(r.str("raw_notes")).isEqualTo("a b c");
        assertThat(r.at("protocol").get("discussed").asString()).isEqualTo("a");
        assertThat(patch("/api/sessions/" + s, Map.of("duration_min", 900)).status()).isEqualTo(422);
        assertThat(patch("/api/sessions/" + s, Map.of("protocol", "text")).status()).isEqualTo(422);
    }

    @Test
    void deleting_session_keeps_notes_on_client() throws Exception {
        long c = client("A");
        long s = session(c, null);
        long note = created("/api/notes", Map.of("text", "x", "client_id", c)).id();
        post("/api/notes/" + note + "/attach", Map.of("client_id", c, "session_id", s));
        assertThat(delete("/api/sessions/" + s).status()).isEqualTo(204);
        var left = get("/api/notes?client_id=" + c).body();
        assertThat(left).hasSize(1);
        assertThat(left.get(0).get("id").asLong()).isEqualTo(note);
        assertThat(left.get(0).get("session_id").isNull()).isTrue();
    }

    @Test
    void too_long_notes_are_rejected_not_truncated() throws Exception {
        long c = client("A");
        long s = session(c, Map.of("raw_notes", "x".repeat(12_001)));
        assertThat(post("/api/sessions/" + s + "/protocol/generate").status()).isEqualTo(422);
    }

    @Test
    void heuristic_strips_cue_prefix_and_unknown_model_is_priced_max() {
        assertThat(HeuristicProtocol.structure("Домашка — вести щоденник").get("homework_draft")).isEqualTo("вести щоденник");
        assertThat(ProtocolService.estimateCost("some-future-model", 1_000_000, 0)).isCloseTo(5.0, within(1e-9));
        assertThat(ProtocolService.estimateCost("claude-sonnet-5", 1500, 600)).isCloseTo(1500 / 1e6 * 2 + 600 / 1e6 * 10, within(1e-9));
        assertThat(List.copyOf(HeuristicProtocol.structure("").keySet())).hasSize(6);
    }

    /**
     * «Минулого разу» used to appear on the newest session of a client and nowhere else: the query
     * took the single most recent *other* session and threw it away when that turned out to be the
     * newer one, with no fallback. Open the fifth of six and the document said «перша сесія».
     */
    @Test
    void every_session_knows_the_one_before_it() throws Exception {
        long c = client("Ніна");
        long first = session(c, Map.of("held_on", "2026-09-01"));
        long middle = session(c, Map.of("held_on", "2026-09-08"));
        long last = session(c, Map.of("held_on", "2026-09-15"));

        assertThat(get("/api/sessions/" + last + "/context").body().at("/previous/id").asLong()).isEqualTo(middle);
        assertThat(get("/api/sessions/" + middle + "/context").body().at("/previous/id").asLong())
                .as("the one in the middle has one before it too").isEqualTo(first);
        assertThat(get("/api/sessions/" + first + "/context").body().at("/previous").isNull())
                .as("and the first one truly has none").isTrue();
    }
}
