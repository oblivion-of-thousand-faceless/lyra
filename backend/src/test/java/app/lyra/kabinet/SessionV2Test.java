package app.lyra.kabinet;

import app.lyra.kabinet.session.HeuristicProtocol;
import app.lyra.kabinet.session.NoteTemplates;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SessionV2Test extends IntegrationTest {

    @Test
    void templates_define_section_keys_and_switch_keeps_matching_sections() throws Exception {
        long c = client("A");
        Res s = created("/api/clients/" + c + "/sessions", Map.of("template", "soap"));
        assertThat(s.at("section_keys").valueStream().map(x -> x.asString()).toList()).containsExactly("subjective", "objective", "assessment", "plan", "homework_draft");
        patch("/api/sessions/" + s.id(), Map.of("protocol", Map.of("plan", "експозиція", "homework_draft", "щоденник")));
        Res sw = patch("/api/sessions/" + s.id(), Map.of("template", "dap"));
        assertThat(sw.str("template")).isEqualTo("dap");
        assertThat(sw.at("protocol").get("plan").asString()).isEqualTo("експозиція");
        assertThat(sw.at("protocol").get("homework_draft").asString()).isEqualTo("щоденник");
        assertThat(sw.at("protocol").has("subjective")).isFalse();
        assertThat(patch("/api/sessions/" + s.id(), Map.of("template", "nope")).status()).isEqualTo(422);
        assertThat(post("/api/clients/" + c + "/sessions", Map.of("template", "x")).status()).isEqualTo(422);
    }

    @Test
    void heuristic_fills_soap_and_birp_sections() {
        var soap = HeuristicProtocol.structure("soap", "Говорили про роботу. Стан: втома.\nДалі: сценарій розмови.\nДомашка: записати три ситуації");
        assertThat(soap.get("subjective")).contains("роботу");
        assertThat(soap.get("objective")).contains("втома");
        assertThat(soap.get("plan")).contains("сценарій");
        assertThat(soap.get("homework_draft")).contains("три ситуації");
        var birp = HeuristicProtocol.structure("birp", "Інтервенція: експозиція.\nРеакція: тривога знизилась.");
        assertThat(birp.get("intervention")).contains("експозиція");
        assertThat(birp.get("response")).contains("знизилась");
        assertThat(NoteTemplates.keys("birp")).containsExactly("behavior", "intervention", "response", "plan", "homework_draft");
    }

    @Test
    void generate_uses_template_and_context_endpoint_shows_golden_thread() throws Exception {
        long c = client("A");
        long prev = session(c, Map.of("held_on", "2026-08-20", "raw_notes", "Говорили про метро. Домашка: дихання"));
        post("/api/sessions/" + prev + "/protocol/generate");
        created("/api/clients/" + c + "/goals", Map.of("title", "Їздити в метро"));
        created("/api/clients/" + c + "/measures", Map.of("instrument", "gad7", "answers", List.of(1, 1, 1, 1, 1, 1, 1)));
        long cur = session(c, Map.of("held_on", "2026-08-27", "template", "dap", "raw_notes", "Стан: спокійніша. Далі: три зупинки."));
        Res ctx = get("/api/sessions/" + cur + "/context");
        assertThat(ctx.at("previous").get("sections").get("discussed").asString()).contains("метро");
        assertThat(ctx.at("goals").get(0).get("title").asString()).isEqualTo("Їздити в метро");
        assertThat(ctx.at("measures").get(0).get("instrument").asString()).isEqualTo("gad7");
        Res gen = post("/api/sessions/" + cur + "/protocol/generate");
        assertThat(gen.at("session").get("protocol").get("data").asString()).contains("спокійніша");
        assertThat(gen.at("session").get("protocol").get("plan").asString()).contains("три зупинки");
    }

    @Test
    void risk_in_session_raises_client_risk() throws Exception {
        long c = client("A");
        long s = session(c, null);
        patch("/api/sessions/" + s, Map.of("risk_level", "high", "risk_note", "план безпеки обговорено"));
        assertThat(get("/api/clients/" + c).str("risk_level")).isEqualTo("high");
        assertThat(patch("/api/sessions/" + s, Map.of("risk_level", "extreme")).status()).isEqualTo(422);
        // the timer and the sign-off are gone: Meet/Zoom keeps the time of the session, and the note is for the therapist
        assertThat(post("/api/sessions/" + s + "/timer/start").status()).isEqualTo(404);
        assertThat(post("/api/sessions/" + s + "/finalize").status()).isEqualTo(404);
    }

    @Test
    void has_note_reflects_raw_text_or_any_section() throws Exception {
        long c = client("A");
        long s = session(c, null);
        assertThat(get("/api/sessions/" + s).at("has_note").asBoolean()).isFalse();
        // sections holding empty strings do not yet amount to a note
        assertThat(patch("/api/sessions/" + s, Map.of("protocol", Map.of("discussed", ""))).at("has_note").asBoolean()).isFalse();
        assertThat(patch("/api/sessions/" + s, Map.of("protocol", Map.of("discussed", "метро"))).at("has_note").asBoolean()).isTrue();
        assertThat(patch("/api/sessions/" + s, Map.of("protocol", Map.of("discussed", ""), "raw_notes", "тези")).at("has_note").asBoolean()).isTrue();
    }

    @Test
    void ai_can_be_disabled_in_settings() throws Exception {
        put("/api/settings", Map.of("ai_enabled", false));
        long c = client("A");
        long s = session(c, Map.of("raw_notes", "Гіпотеза: втома"));
        Res r = post("/api/sessions/" + s + "/protocol/generate");
        assertThat(r.str("source")).isEqualTo("heuristic");
        // The reason is the setting, exactly. `isIn("no_key", "ai_disabled")` was satisfied by `no_key`
        // every run, because CI has no API key: the whole `ai_enabled` branch could have been deleted and
        // the one test named after the setting stayed green. The person's own choice is now reported ahead
        // of ours, which is both the truer answer and the only observable one.
        assertThat(r.str("reason")).isEqualTo("ai_disabled");

        put("/api/settings", Map.of("ai_enabled", true));
        long s2 = session(c, Map.of("raw_notes", "Гіпотеза: втома"));
        assertThat(post("/api/sessions/" + s2 + "/protocol/generate").str("reason")).isEqualTo("no_key");
    }
}
