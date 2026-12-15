package app.lyra.kabinet;

import app.lyra.kabinet.audit.AccessLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ClientTest extends IntegrationTest {
    @Autowired AccessLogRepository accessLog;

    private List<String> names(String path) throws Exception {
        return get(path).body().valueStream().map(n -> n.get("name").asString()).toList();
    }

    @Test
    void create_requires_only_name() throws Exception {
        Res r = created("/api/clients", Map.of("name", "Оксана"));
        assertThat(r.str("name")).isEqualTo("Оксана");
        assertThat(r.str("channel")).isEqualTo("");
        assertThat(r.str("status")).isEqualTo("active");
        assertThat(r.at("started_on").isNull()).isTrue();
        assertThat(r.at("archived_at").isNull()).isTrue();
    }

    @Test
    void blank_name_and_unknown_channel_rejected() throws Exception {
        assertThat(post("/api/clients", Map.of("name", "   ")).status()).isEqualTo(422);
        assertThat(post("/api/clients", Map.of()).status()).isEqualTo(422);
        assertThat(post("/api/clients", Map.of("name", "A", "channel", "telegram")).status()).isEqualTo(422);
    }

    @Test
    void full_card_roundtrip() throws Exception {
        var payload = Map.of("name", "Клієнт 7", "channel", "skype", "status", "paused", "started_on", "2026-03-01",
                "rate", "1200 ₴", "frequency", "раз на тиждень", "note", "перенесли з блокнота");
        long id = created("/api/clients", payload).id();
        Res fetched = get("/api/clients/" + id);
        payload.forEach((k, v) -> assertThat(fetched.str(k)).isEqualTo(v));
    }

    @Test
    void patch_partial_keeps_other_fields_and_validates() throws Exception {
        long id = created("/api/clients", Map.of("name", "Іра", "channel", "mindly", "note", "n")).id();
        Res r = patch("/api/clients/" + id, Map.of("status", "finished"));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.str("status")).isEqualTo("finished");
        assertThat(r.str("channel")).isEqualTo("mindly");
        assertThat(r.str("note")).isEqualTo("n");
        assertThat(patch("/api/clients/" + id, Map.of("name", " ")).status()).isEqualTo(422);
        assertThat(patch("/api/clients/" + id, Map.of("status", "gone")).status()).isEqualTo(422);
        // clear the date with an explicit null
        patch("/api/clients/" + id, Map.of("started_on", "2026-01-01"));
        assertThat(patch("/api/clients/" + id, obj("started_on", null)).at("started_on").isNull()).isTrue();
    }

    @Test
    void search_is_case_insensitive_for_cyrillic_and_looks_into_note() throws Exception {
        client("Марія");
        client("Олег");
        created("/api/clients", Map.of("name", "A", "note", "панічні атаки"));
        assertThat(names("/api/clients?q=марі")).containsExactly("Марія");
        assertThat(names("/api/clients?q=ПАНІЧ")).containsExactly("A");
    }

    @Test
    void list_orders_active_first_then_by_name() throws Exception {
        created("/api/clients", Map.of("name", "Яна", "status", "finished"));
        created("/api/clients", Map.of("name", "Богдан", "status", "paused"));
        client("юля");
        client("Андрій");
        assertThat(names("/api/clients")).containsExactly("Андрій", "юля", "Богдан", "Яна");
    }

    @Test
    void archive_hides_from_default_list_and_is_reversible() throws Exception {
        long id = client("Архівний");
        Res r = post("/api/clients/" + id + "/archive");
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.str("archived_at")).isNotNull();
        assertThat(get("/api/clients").body()).isEmpty();
        assertThat(names("/api/clients?archived=true")).containsExactly("Архівний");
        assertThat(post("/api/clients/" + id + "/archive").str("archived_at")).isEqualTo(r.str("archived_at"));
        post("/api/clients/" + id + "/unarchive");
        assertThat(names("/api/clients")).containsExactly("Архівний");
    }

    @Test
    void delete_removes_client_and_missing_is_404() throws Exception {
        long id = client("X");
        assertThat(delete("/api/clients/" + id).status()).isEqualTo(204);
        assertThat(get("/api/clients/" + id).status()).isEqualTo(404);
        assertThat(get("/api/clients/999999").status()).isEqualTo(404);
    }

    /**
     * A practice of eighteen is a list, and a list has a shape: every card carries its summary, and those
     * summaries are one aggregate over the whole list rather than a query per person. The old version of
     * this test asserted the size of its own fixture and nothing else.
     */
    @Test
    void a_practice_of_eighteen_comes_back_as_one_list_with_every_summary_on_it() throws Exception {
        for (int i = 0; i < 18; i++) client(String.format("Клієнт %02d", i));
        var rows = get("/api/clients").body();
        assertThat(rows).hasSize(18);
        var names = rows.valueStream().map(n -> n.get("name").asText()).toList();
        assertThat(names).doesNotHaveDuplicates().hasSize(18);
        for (var row : rows) {
            assertThat(row.propertyNames()).as("%s", row.get("name").asText()).contains("summary", "status", "tags");
            assertThat(row.get("summary").isNull()).as("every card carries its own summary").isFalse();
            assertThat(row.at("/summary/sessions_count").isNull()).isFalse();
        }
    }

    @Test
    void viewing_a_card_is_written_to_access_log() throws Exception {
        long id = client("Аудит");
        get("/api/clients/" + id);
        var rows = accessLog.findTop200ByClientIdOrderByAtDesc(id);
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().getAction()).isEqualTo("view_client");
    }
}
