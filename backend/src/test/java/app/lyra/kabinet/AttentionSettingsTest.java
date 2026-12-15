package app.lyra.kabinet;

import app.lyra.kabinet.checkin.CheckinRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The thresholds of the attention rules are configurable by the therapist; the defaults are evidence-based.
 * The "gone quiet in the portal" rule catches people who have dropped off, not people who never used the portal.
 */
class AttentionSettingsTest extends IntegrationTest {
    /** The practice plans and counts by this calendar; the JVM's disagrees for an hour or two each night. */
    private static final java.time.ZoneId KYIV = java.time.ZoneId.of("Europe/Kyiv");
    @Autowired CheckinRepository checkins;

    private List<String> reasons(long clientId) throws Exception {
        return get("/api/feed").at("clients").valueStream()
                .filter(c -> c.get("client_id").asLong() == clientId)
                .flatMap(c -> c.get("reasons").valueStream())
                .map(r -> r.get("code").asString()).toList();
    }

    /** A check-in made through the portal, backdated by the required number of days. */
    private void portalCheckin(long clientId, int mood, int daysAgo) throws Exception {
        String url = post("/api/clients/" + clientId + "/access", Map.of()).str("url");
        String token = url.substring(url.lastIndexOf("/c/") + 3);
        Res r = call(org.springframework.http.HttpMethod.POST, "/api/portal/" + token + "/checkins",
                Map.of("mood", mood), null);
        assertThat(r.status()).as(r.text()).isEqualTo(201);
        if (daysAgo > 0) {
            var ch = checkins.findById(r.id()).orElseThrow();
            ch.setAt(Instant.now().minus(Duration.ofDays(daysAgo)));
            checkins.save(ch);
        }
    }

    @Test
    void score_delta_threshold_is_configurable() throws Exception {
        long c = client("Оксана");
        // a worsening of 3 points: with the default (5) that is not yet cause for concern
        created("/api/clients/" + c + "/measures", Map.of("instrument", "phq9", "answers", List.of(1, 1, 1, 0, 0, 0, 0, 0, 0)));
        created("/api/clients/" + c + "/measures", Map.of("instrument", "phq9", "answers", List.of(1, 1, 1, 1, 1, 1, 0, 0, 0)));
        assertThat(reasons(c)).doesNotContain("score_worse");

        assertThat(put("/api/settings", Map.of("attention_score_delta", 3)).status()).isEqualTo(200);
        assertThat(reasons(c)).contains("score_worse");
    }

    @Test
    void low_mood_rule_follows_count_and_max_settings() throws Exception {
        long c = client("Андрій");
        portalCheckin(c, 2, 0);
        portalCheckin(c, 2, 0);
        // by default three check-ins in a row are required — two are not enough
        assertThat(reasons(c)).doesNotContain("mood_low");

        put("/api/settings", Map.of("attention_low_mood_count", 2));
        assertThat(reasons(c)).contains("mood_low");

        // we move the bar for "low" below our twos — and the rule switches itself off
        put("/api/settings", Map.of("attention_low_mood_max", 1));
        assertThat(reasons(c)).doesNotContain("mood_low");
    }

    @Test
    void portal_quiet_fires_only_for_someone_who_was_active() throws Exception {
        long quiet = client("Затих");
        long never = client("Ніколи не заходив");
        portalCheckin(quiet, 4, 20);

        assertThat(reasons(quiet)).contains("portal_quiet");
        assertThat(reasons(never)).doesNotContain("portal_quiet");

        // the threshold is larger than the gap — the rule stays silent
        put("/api/settings", Map.of("attention_quiet_days", 30));
        assertThat(reasons(quiet)).doesNotContain("portal_quiet");

        // and it can be switched off entirely
        put("/api/settings", Map.of("attention_quiet_days", 14, "attention_quiet_enabled", false));
        assertThat(reasons(quiet)).doesNotContain("portal_quiet");
    }

    @Test
    void filling_a_scale_counts_as_portal_activity() throws Exception {
        long c = client("Заповнює лише шкали");
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String token = url.substring(url.lastIndexOf("/c/") + 3);
        long m = created("/api/clients/" + c + "/measures", Map.of("instrument", "gad7")).id();
        Res filled = call(org.springframework.http.HttpMethod.POST, "/api/portal/" + token + "/measures/" + m,
                Map.of("answers", List.of(1, 1, 0, 0, 0, 0, 0)), null);
        assertThat(filled.status()).as(filled.text()).isEqualTo(200);

        // a measure was filled in just now — the client is active, not "gone quiet"
        assertThat(reasons(c)).doesNotContain("portal_quiet");
    }

    @Test
    void no_session_reason_carries_the_count_apart_from_the_date() throws Exception {
        long c = client("Давно");
        session(c, Map.of("held_on", LocalDate.now(KYIV).minusDays(45).toString()));
        var detail = get("/api/feed").at("clients").valueStream()
                .filter(x -> x.get("client_id").asLong() == c)
                .flatMap(x -> x.get("reasons").valueStream())
                .filter(r -> r.get("code").asString().equals("no_session"))
                .findFirst().orElseThrow().get("detail").asString();
        // "how many days|when": the number is interpolated into the caption and the date stays a detail,
        // which is why i18n no longer contains a hard-coded "30 days"
        assertThat(detail).isEqualTo("45|" + LocalDate.now(KYIV).minusDays(45));
    }

    @Test
    void long_abandoned_portal_is_not_reported_as_newly_quiet() throws Exception {
        long c = client("Покинув давно");
        portalCheckin(c, 3, 120);
        assertThat(reasons(c)).doesNotContain("portal_quiet");
    }

    @Test
    void thresholds_are_validated() throws Exception {
        assertThat(put("/api/settings", Map.of("attention_score_delta", 0)).status()).isEqualTo(422);
        assertThat(put("/api/settings", Map.of("attention_low_mood_count", 1)).status()).isEqualTo(422);
        assertThat(put("/api/settings", Map.of("attention_no_session_days", 1)).status()).isEqualTo(422);
        assertThat(put("/api/settings", Map.of("attention_quiet_enabled", "так")).status()).isEqualTo(422);
        Res ok = get("/api/settings");
        assertThat(ok.at("attention_score_delta").asInt()).isEqualTo(5);
        assertThat(ok.at("attention_quiet_enabled").asBoolean()).isTrue();
    }
}
