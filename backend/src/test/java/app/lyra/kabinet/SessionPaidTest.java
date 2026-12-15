package app.lyra.kabinet;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Payment lives on the session itself: no separate "Payments" section is needed for it. */
class SessionPaidTest extends IntegrationTest {

    @Test
    void paid_toggle_sets_time_and_takes_amount_from_fee() throws Exception {
        long c = created("/api/clients", Map.of("name", "Оксана", "fee_default", 1100)).id();
        long s = session(c, Map.of());

        Res before = get("/api/sessions/" + s);
        assertThat(before.at("paid_at").isNull()).isTrue();
        assertThat(before.at("paid_amount").isNull()).isTrue();

        Res paid = patch("/api/sessions/" + s, Map.of("paid", true));
        assertThat(paid.status()).as(paid.text()).isEqualTo(200);
        assertThat(paid.at("paid_at").isNull()).isFalse();
        assertThat(paid.at("paid_amount").asDouble()).isEqualTo(1100.0);

        // un-marking the payment clears both the time and the amount
        Res unpaid = patch("/api/sessions/" + s, Map.of("paid", false));
        assertThat(unpaid.at("paid_at").isNull()).isTrue();
        assertThat(unpaid.at("paid_amount").isNull()).isTrue();
    }

    @Test
    void explicit_amount_marks_session_paid_and_may_differ_from_fee() throws Exception {
        long c = created("/api/clients", Map.of("name", "Андрій", "fee_default", 1500)).id();
        long s = session(c, Map.of());

        // the therapist received less than their rate — the explicit amount wins
        Res r = patch("/api/sessions/" + s, Map.of("paid_amount", 1200));
        assertThat(r.at("paid_amount").asDouble()).isEqualTo(1200.0);
        assertThat(r.at("paid_at").isNull()).isFalse();
        assertThat(r.at("fee").asDouble()).isEqualTo(1500.0);

        assertThat(patch("/api/sessions/" + s, Map.of("paid_amount", -1)).status()).isEqualTo(422);
        assertThat(patch("/api/sessions/" + s, Map.of("paid_amount", "багато")).status()).isEqualTo(422);
    }


    @Test
    void paid_accepts_string_boolean_from_forms() throws Exception {
        long c = created("/api/clients", Map.of("name", "Денис", "fee_default", 700)).id();
        long s = session(c, Map.of());
        assertThat(patch("/api/sessions/" + s, Map.of("paid", "true")).at("paid_at").isNull()).isFalse();
        assertThat(patch("/api/sessions/" + s, Map.of("paid", "false")).at("paid_at").isNull()).isTrue();
    }

    @Test
    void paid_without_fee_leaves_amount_empty() throws Exception {
        long c = client("Марія");
        long s = session(c, Map.of());
        Res r = patch("/api/sessions/" + s, Map.of("paid", true));
        assertThat(r.at("paid_at").isNull()).isFalse();
        assertThat(r.at("paid_amount").isNull()).isTrue();
    }
}
