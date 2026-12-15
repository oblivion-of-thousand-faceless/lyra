package app.lyra.kabinet;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A memo (kind=memo) is the therapist's private context: something to remember next time.
 * It never reaches the input to protocol generation.
 */
class NoteKindTest extends IntegrationTest {

    @Test
    void note_is_default_kind_and_memo_is_explicit() throws Exception {
        Res plain = created("/api/notes", Map.of("text", "звичайна думка"));
        assertThat(plain.str("kind")).isEqualTo("note");

        Res memo = created("/api/notes", Map.of("text", "спитати про сестру", "kind", "memo"));
        assertThat(memo.str("kind")).isEqualTo("memo");

        assertThat(post("/api/notes", Map.of("text", "х", "kind", "вигадка")).status()).isEqualTo(422);
    }

    @Test
    void list_filters_by_kind() throws Exception {
        long c = client("Оксана");
        created("/api/notes", Map.of("text", "думка про сесію", "client_id", c));
        created("/api/notes", Map.of("text", "спитати про батька", "client_id", c, "kind", "memo"));

        assertThat(get("/api/notes?client_id=" + c).body()).hasSize(2);
        assertThat(get("/api/notes?client_id=" + c + "&kind=memo").body()).hasSize(1);
        assertThat(get("/api/notes?client_id=" + c + "&kind=memo").body().get(0).get("text").asString())
                .isEqualTo("спитати про батька");
        assertThat(get("/api/notes?client_id=" + c + "&kind=note").body()).hasSize(1);
        assertThat(get("/api/notes?kind=хибний").status()).isEqualTo(422);
    }

    @Test
    void memo_attached_to_session_is_not_used_for_protocol() throws Exception {
        long c = client("Андрій");
        long s = session(c, Map.of("raw_notes", "Говорили про кордони на роботі"));

        long note = created("/api/notes", Map.of("text", "ДОДАТКОВА ДУМКА ПРО СЕСІЮ")).id();
        long memo = created("/api/notes", Map.of("text", "ПРИВАТНА ПАМЯТКА ТЕРАПЕВТА", "kind", "memo")).id();
        post("/api/notes/" + note + "/attach", Map.of("client_id", c, "session_id", s));
        post("/api/notes/" + memo + "/attach", Map.of("client_id", c, "session_id", s));

        Res generated = post("/api/sessions/" + s + "/protocol/generate");
        assertThat(generated.status()).as(generated.text()).isEqualTo(200);
        assertThat(generated.text()).contains("ДОДАТКОВА ДУМКА");
        assertThat(generated.text()).doesNotContain("ПРИВАТНА ПАМЯТКА");
    }

    @Test
    void kind_can_be_changed_later() throws Exception {
        long id = created("/api/notes", Map.of("text", "потім стане памʼяткою")).id();
        assertThat(patch("/api/notes/" + id, Map.of("kind", "memo")).str("kind")).isEqualTo("memo");
        assertThat(patch("/api/notes/" + id, Map.of("kind", "інше")).status()).isEqualTo(422);
    }
}
