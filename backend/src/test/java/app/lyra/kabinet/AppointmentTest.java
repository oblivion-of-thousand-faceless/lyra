package app.lyra.kabinet;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AppointmentTest extends IntegrationTest {
    Instant tomorrow10() {
        return Instant.now().truncatedTo(ChronoUnit.DAYS).plus(Duration.ofHours(34));
    }

    @Test
    void create_single_and_list_in_range_with_client_name() throws Exception {
        long c = client("Оксана");
        Res r = post("/api/appointments", Map.of("client_id", c, "starts_at", tomorrow10().toString(), "duration_min", 50, "kind", "online"));
        assertThat(r.status()).as(r.text()).isEqualTo(201);
        assertThat(r.body()).hasSize(1);
        assertThat(r.body().get(0).get("client_name").asString()).isEqualTo("Оксана");
        assertThat(r.body().get(0).get("status").asString()).isEqualTo("planned");
        Res list = get("/api/appointments?from=" + Instant.now() + "&to=" + Instant.now().plus(Duration.ofDays(3)));
        assertThat(list.body()).hasSize(1);
        assertThat(get("/api/appointments?from=" + Instant.now().plus(Duration.ofDays(3)) + "&to=" + Instant.now().plus(Duration.ofDays(5))).body()).isEmpty();
    }

    @Test
    void weekly_series_and_delete_scope() throws Exception {
        long c = client("A");
        Res r = post("/api/appointments", Map.of("client_id", c, "starts_at", tomorrow10().toString(), "repeat_weeks", 3));
        assertThat(r.body()).hasSize(4);
        long seriesId = r.body().get(0).get("series_id").asLong();
        assertThat(r.body().valueStream().allMatch(a -> a.get("series_id").asLong() == seriesId)).isTrue();
        long second = r.body().get(1).get("id").asLong();
        assertThat(delete("/api/appointments/" + second + "?scope=series").status()).isEqualTo(204);
        Res left = get("/api/appointments?from=" + Instant.now() + "&to=" + Instant.now().plus(Duration.ofDays(60)));
        assertThat(left.body()).hasSize(1);
    }

    @Test
    void appointment_to_session_is_idempotent_and_marks_held() throws Exception {
        long c = created("/api/clients", Map.of("name", "A", "fee_default", 1200)).id();
        long a = post("/api/appointments", Map.of("client_id", c, "starts_at", tomorrow10().toString())).body().get(0).get("id").asLong();
        Res s1 = post("/api/appointments/" + a + "/session");
        assertThat(s1.status()).isEqualTo(200);
        long sid = s1.at("session_id").asLong();
        assertThat(post("/api/appointments/" + a + "/session").at("session_id").asLong()).isEqualTo(sid);
        Res s = get("/api/sessions/" + sid);
        assertThat(s.at("fee").decimalValue().intValue()).isEqualTo(1200);
        assertThat(s.at("duration_min").asInt()).isEqualTo(50);
        Res list = get("/api/appointments?from=" + Instant.now() + "&to=" + Instant.now().plus(Duration.ofDays(3)));
        assertThat(list.body().get(0).get("status").asString()).isEqualTo("held");
    }

    @Test
    void patch_validates_and_foreign_client_is_404() throws Exception {
        long c = client("A");
        long a = post("/api/appointments", Map.of("client_id", c, "starts_at", tomorrow10().toString())).body().get(0).get("id").asLong();
        assertThat(patch("/api/appointments/" + a, Map.of("status", "no_show")).str("status")).isEqualTo("no_show");
        assertThat(patch("/api/appointments/" + a, Map.of("status", "gone")).status()).isEqualTo(422);
        assertThat(patch("/api/appointments/" + a, Map.of("duration_min", 2)).status()).isEqualTo(422);
        assertThat(post("/api/appointments", Map.of("client_id", 999999, "starts_at", tomorrow10().toString())).status()).isEqualTo(404);
        assertThat(post("/api/appointments", Map.of("client_id", c)).status()).isEqualTo(422);
    }
}
