package app.lyra.kabinet;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class NoteTest extends IntegrationTest {

    private List<Long> ids(String path) throws Exception {
        return get(path).body().valueStream().map(n -> n.get("id").asLong()).toList();
    }

    @Test
    void note_without_client_lands_in_unattached() throws Exception {
        Res r = created("/api/notes", Map.of("text", "згадати про сон"));
        assertThat(r.at("client_id").isNull()).isTrue();
        assertThat(r.at("attached_at").isNull()).isTrue();
        assertThat(r.str("client_uuid")).isNotBlank();
        assertThat(ids("/api/notes?unattached=true")).containsExactly(r.id());
    }

    @Test
    void blank_text_rejected() throws Exception {
        assertThat(post("/api/notes", Map.of("text", "  \n")).status()).isEqualTo(422);
        assertThat(post("/api/notes", Map.of()).status()).isEqualTo(422);
    }

    @Test
    void same_client_uuid_is_idempotent() throws Exception {
        var body = Map.of("text", "думка", "client_uuid", "11111111-1111-1111-1111-111111111111");
        Res first = created("/api/notes", body);
        Res second = created("/api/notes", Map.of("text", "інший", "client_uuid", body.get("client_uuid")));
        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.str("text")).isEqualTo("думка");
        assertThat(get("/api/notes").body()).hasSize(1);
    }

    @Test
    void captured_at_from_client_is_kept() throws Exception {
        Res r = created("/api/notes", Map.of("text", "з метро", "captured_at", "2026-08-30T07:15:00Z"));
        assertThat(r.str("captured_at")).startsWith("2026-08-30T07:15:00");
    }

    @Test
    void attach_and_detach() throws Exception {
        long c = client("Оксана");
        long note = created("/api/notes", Map.of("text", "про кордони")).id();
        Res r = post("/api/notes/" + note + "/attach", Map.of("client_id", c));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.at("client_id").asLong()).isEqualTo(c);
        assertThat(r.str("attached_at")).isNotNull();
        assertThat(get("/api/notes?unattached=true").body()).isEmpty();
        assertThat(ids("/api/notes?client_id=" + c)).containsExactly(note);

        Res back = post("/api/notes/" + note + "/attach", obj("client_id", null));
        assertThat(back.at("client_id").isNull()).isTrue();
        assertThat(back.at("attached_at").isNull()).isTrue();
        assertThat(get("/api/notes?unattached=true").body()).hasSize(1);
    }

    @Test
    void attach_to_missing_or_foreign_client_is_404() throws Exception {
        long note = created("/api/notes", Map.of("text", "x")).id();
        assertThat(post("/api/notes/" + note + "/attach", Map.of("client_id", 999999)).status()).isEqualTo(404);
        MockHttpSession other = register(uniqueEmail(), PASSWORD, "");
        long foreign = call(org.springframework.http.HttpMethod.POST, "/api/clients", Map.of("name", "Чужий"), other).id();
        assertThat(post("/api/notes/" + note + "/attach", Map.of("client_id", foreign)).status()).isEqualTo(404);
    }

    @Test
    void create_directly_for_client_and_newest_first() throws Exception {
        long c = client("Оксана");
        Res n = created("/api/notes", Map.of("text", "після сесії", "client_id", c));
        assertThat(n.at("client_id").asLong()).isEqualTo(c);
        assertThat(n.str("attached_at")).isNotNull();
        created("/api/notes", Map.of("text", "перша", "captured_at", "2026-09-01T10:00:00Z"));
        created("/api/notes", Map.of("text", "друга", "captured_at", "2026-09-01T11:00:00Z"));
        created("/api/notes", Map.of("text", "стара", "captured_at", "2026-08-01T11:00:00Z"));
        var texts = get("/api/notes?unattached=true").body().valueStream().map(x -> x.get("text").asString()).toList();
        assertThat(texts).containsExactly("друга", "перша", "стара");
    }

    @Test
    void patch_text() throws Exception {
        long id = created("/api/notes", Map.of("text", "чернетка")).id();
        assertThat(patch("/api/notes/" + id, Map.of("text", "виправлено")).str("text")).isEqualTo("виправлено");
        assertThat(patch("/api/notes/" + id, Map.of("text", " ")).status()).isEqualTo(422);
    }

    @Test
    void batch_sync_is_idempotent_and_partial_failures_do_not_block() throws Exception {
        var items = List.of(
                Map.of("text", "a", "client_uuid", "u-a"),
                Map.of("text", "b", "client_uuid", "u-b", "client_id", 999999),
                Map.of("text", "c", "client_uuid", "u-c"));
        Res r = post("/api/notes/batch", items);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.body().valueStream().map(x -> x.get("client_uuid").asString()).toList()).containsExactly("u-a", "u-b", "u-c");
        assertThat(r.body().get(0).get("note").isNull()).isFalse();
        assertThat(r.body().get(1).get("note").isNull()).isTrue();
        assertThat(r.body().get(1).get("error").asString()).isNotBlank();
        post("/api/notes/batch", items);
        assertThat(get("/api/notes").body()).hasSize(2);
    }

    @Test
    void deleting_client_deletes_their_notes_but_not_loose_ones() throws Exception {
        long c = client("Оксана");
        created("/api/notes", Map.of("text", "x", "client_id", c));
        long loose = created("/api/notes", Map.of("text", "loose")).id();
        delete("/api/clients/" + c);
        assertThat(ids("/api/notes")).containsExactly(loose);
    }

    @Test
    void delete_note() throws Exception {
        long id = created("/api/notes", Map.of("text", "x")).id();
        assertThat(delete("/api/notes/" + id).status()).isEqualTo(204);
        assertThat(delete("/api/notes/" + id).status()).isEqualTo(404);
    }

    @Test
    void search_across_all_notes() throws Exception {
        long c = client("A");
        created("/api/notes", Map.of("text", "Про Кордони з мамою", "client_id", c));
        created("/api/notes", Map.of("text", "вільна думка про сон"));
        var texts = get("/api/notes?q=кордон").body().valueStream().map(x -> x.get("text").asString()).toList();
        assertThat(texts).containsExactly("Про Кордони з мамою");
        assertThat(get("/api/notes?q=про").body()).hasSize(2);
    }
}
