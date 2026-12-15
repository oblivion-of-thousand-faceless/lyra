package app.lyra.kabinet;

import app.lyra.kabinet.homework.DraftSplitter;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HomeworkTest extends IntegrationTest {

    @Test
    void split_draft_handles_numbers_bullets_dupes_and_keeps_paragraph_whole() {
        assertThat(DraftSplitter.split("1. Щоденник тривоги\n- Спати о 23:00\n• Прогулянка 20 хв\n\n2) Щоденник тривоги\nпросто рядок"))
                .containsExactly("Щоденник тривоги", "Спати о 23:00", "Прогулянка 20 хв", "просто рядок");
        assertThat(DraftSplitter.split("Спати о 23:00. Без телефону в ліжку."))
                .containsExactly("Спати о 23:00. Без телефону в ліжку.");
    }

    @Test
    void create_and_list() throws Exception {
        long c = client("Оксана");
        Res hw = created("/api/clients/" + c + "/homework", Map.of("text", "Щоденник", "due_on", "2026-09-08"));
        assertThat(hw.at("done_at").isNull()).isTrue();
        assertThat(hw.str("done_by")).isEqualTo("");
        assertThat(get("/api/clients/" + c + "/homework").body()).hasSize(1);
        assertThat(post("/api/clients/" + c + "/homework", Map.of("text", " ")).status()).isEqualTo(422);
    }

    @Test
    void from_draft_creates_tasks_and_is_idempotent() throws Exception {
        long c = client("A");
        long s = session(c, null);
        patch("/api/sessions/" + s, Map.of("protocol", Map.of("homework_draft", "1. Щоденник\n2. Прогулянка")));
        Res r = post("/api/sessions/" + s + "/homework/from-draft");
        assertThat(r.status()).isEqualTo(201);
        assertThat(r.body().valueStream().map(h -> h.get("text").asString()).toList()).containsExactly("Щоденник", "Прогулянка");
        assertThat(r.body().valueStream().allMatch(h -> h.get("session_id").asLong() == s)).isTrue();
        assertThat(post("/api/sessions/" + s + "/homework/from-draft").body()).isEmpty();
        assertThat(get("/api/clients/" + c + "/homework").body()).hasSize(2);
    }

    @Test
    void from_empty_draft_is_422() throws Exception {
        long c = client("A");
        long s = session(c, null);
        assertThat(post("/api/sessions/" + s + "/homework/from-draft").status()).isEqualTo(422);
    }

    @Test
    void toggle_marks_therapist_and_back() throws Exception {
        long c = client("A");
        long id = created("/api/clients/" + c + "/homework", Map.of("text", "x")).id();
        Res done = post("/api/homework/" + id + "/toggle");
        assertThat(done.str("done_at")).isNotNull();
        assertThat(done.str("done_by")).isEqualTo("therapist");
        Res undone = post("/api/homework/" + id + "/toggle");
        assertThat(undone.at("done_at").isNull()).isTrue();
        assertThat(undone.str("done_by")).isEqualTo("");
    }

    @Test
    void list_order_open_by_due_then_done() throws Exception {
        long c = client("A");
        created("/api/clients/" + c + "/homework", Map.of("text", "без дати"));
        created("/api/clients/" + c + "/homework", Map.of("text", "пізніше", "due_on", "2026-09-20"));
        created("/api/clients/" + c + "/homework", Map.of("text", "скоро", "due_on", "2026-09-05"));
        long done = created("/api/clients/" + c + "/homework", Map.of("text", "зроблено", "due_on", "2026-09-01")).id();
        post("/api/homework/" + done + "/toggle");
        var texts = get("/api/clients/" + c + "/homework").body().valueStream().map(h -> h.get("text").asString()).toList();
        assertThat(texts).containsExactly("скоро", "пізніше", "без дати", "зроблено");
    }

    @Test
    void homework_survives_session_deletion_and_session_must_belong_to_client() throws Exception {
        long a = client("A"), b = client("B");
        long s = session(a, null);
        long id = created("/api/clients/" + a + "/homework", Map.of("text", "x", "session_id", s)).id();
        delete("/api/sessions/" + s);
        var rows = get("/api/clients/" + a + "/homework").body();
        assertThat(rows.get(0).get("id").asLong()).isEqualTo(id);
        assertThat(rows.get(0).get("session_id").isNull()).isTrue();
        long sb = session(b, null);
        assertThat(post("/api/clients/" + a + "/homework", Map.of("text", "x", "session_id", sb)).status()).isEqualTo(422);
    }

    @Test
    void patch_and_delete() throws Exception {
        long c = client("A");
        long id = created("/api/clients/" + c + "/homework", Map.of("text", "x")).id();
        Res r = patch("/api/homework/" + id, Map.of("text", "y", "due_on", "2026-10-01"));
        assertThat(r.str("text")).isEqualTo("y");
        assertThat(r.str("due_on")).isEqualTo("2026-10-01");
        assertThat(patch("/api/homework/" + id, obj("due_on", null)).at("due_on").isNull()).isTrue();
        assertThat(delete("/api/homework/" + id).status()).isEqualTo(204);
        assertThat(get("/api/clients/" + c + "/homework").body()).isEmpty();
    }
}
